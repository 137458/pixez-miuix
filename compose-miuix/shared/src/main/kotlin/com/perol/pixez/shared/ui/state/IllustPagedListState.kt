package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.ui.AppConstants
import kotlinx.coroutines.CancellationException

/**
 * 单页数据源结果：本页作品与下一页 URL（null 表示没有更多页）。
 */
data class IllustPagedPage(
    val illusts: List<Illust>,
    val nextUrl: String?,
)

/**
 * 插画分页加载状态机（架构审查 高-4）：首屏加载 + 触底翻页 + generation 竞态守卫 +
 * 失败重试语义，以 RankingScreen 版语义为基准单点实现，替代各 Screen 手抄的分页状态机。
 *
 * 过滤链复用 [FilterableIllustListState]（高-3，原始/过滤双列表 + 版本信号本地重过滤），
 * 本类只承担分页与竞态：数据源以 [fetch] suspend lambda 注入（nextUrl == null 拉首页），
 * 过滤闭包与版本号以 [filter] / [filterVersionProvider] 注入，每次写入列表时读取最新版本，
 * 不引入新依赖。
 */
class IllustPagedListState(
    /** 数据源：nextUrl == null 拉首页，非 null 拉指定页；失败以异常抛出（取消异常照常传播）。 */
    private val fetch: suspend (nextUrl: String?) -> IllustPagedPage,
    /** 注入的过滤闭包：实现须在每次调用时读取最新过滤设置（如 banRepository.filterIllustsBySettings）。 */
    filter: suspend (List<Illust>) -> List<Illust>,
    /** 过滤版本号提供者（如 SettingsRepository::filterChangeVersion），每次写入/重过滤时读取最新值。 */
    private val filterVersionProvider: () -> Int,
) {
    private val filterable = FilterableIllustListState(filter, filterVersionProvider())

    /** 过滤前的原始累积列表；无数据时为 null。 */
    val rawIllusts: List<Illust>? get() = filterable.rawIllusts

    /** 过滤后的展示列表。 */
    val filteredIllusts: List<Illust>? get() = filterable.filteredIllusts

    /** 下一页 URL；null 表示没有更多页。快照状态：UI 组合期直读（如 hasMore = nextUrl != null）。 */
    var nextUrl by mutableStateOf<String?>(null)
        private set

    /** 首屏失败且无任何数据时的错误（保留旧列表的失败不写入）。快照状态：驱动 Loading/Error 占位切换。 */
    var initialError by mutableStateOf<Throwable?>(null)
        private set

    /** 首屏/强制刷新进行中。快照状态：驱动下拉刷新指示。 */
    var isRefreshing by mutableStateOf(false)
        private set

    /** 触底翻页进行中。快照状态：驱动列表尾部加载指示。 */
    var isLoadingMore by mutableStateOf(false)
        private set

    /** 最近一次翻页失败的错误（generation 失配的过期错误不写入）。快照状态：驱动触底重试入口。 */
    var loadMoreError by mutableStateOf<Throwable?>(null)
        private set

    /**
     * 竞态守卫代数：首屏/刷新递增，翻页捕获当前值，失配的在途结果一律丢弃。
     * 仅状态机内部守卫与测试断言消费，UI 不读，普通 var 即可（同 FilterableIllustListState.appliedFilterVersion）。
     */
    var generation: Int = 0
        private set

    /**
     * 翻页请求令牌（R-03）：每次 [loadMore] 递增并捕获，finally 时与当前值比对，
     * 使同代内先结束的旧请求无法清除后起请求的在途标志。UI 不读，普通 var 即可。
     */
    private var loadMoreToken: Int = 0

    /**
     * 首屏加载或强制刷新：递增 [generation] 作废所有在途翻页并复位其加载态，再拉取首页。
     * 非 force 且已有数据且无首屏错误时早退（缓存命中，不做网络请求）。
     * 早退判断必须先于 generation/翻页标志复位执行：缓存命中不重新加载，
     * 因而也不得作废在途翻页或清除 footer 的重试入口。
     *
     * @return [PagedLoadOutcome]：屏幕据此决定是否写恢复快照与回顶，不再比较列表引用（UI-8）。
     */
    suspend fun loadFirst(force: Boolean = false): PagedLoadOutcome {
        if (!force && filteredIllusts != null && initialError == null) return PagedLoadOutcome.Skipped
        val myGeneration = ++generation
        // 作废在途翻页：复位其加载态与错误（RankingScreen.kt:127-128 语义），
        // 使旧 loadMore 完成时因代数失配被整体拒绝。
        isLoadingMore = false
        loadMoreError = null
        isRefreshing = true
        if (filteredIllusts == null) {
            initialError = null
        }
        var outcome = PagedLoadOutcome.Discarded
        try {
            val page = fetch(null)
            if (myGeneration == generation) {
                filterable.replace(
                    page.illusts,
                    filterVersionProvider(),
                    isStillValid = { myGeneration == generation },
                )
                // 过滤是挂起闭包（R-02）：期间若发生 reset/刷新，游标与结果态同样不得写回。
                if (myGeneration == generation) {
                    nextUrl = page.nextUrl
                    initialError = null
                    loadMoreError = null
                    outcome = PagedLoadOutcome.Written
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // 过滤与网络同等属于加载步骤：黑名单读取失败应进入可重试错误态，不得穿透调用方。
            if (myGeneration == generation) {
                if (filteredIllusts == null) {
                    initialError = error
                }
                outcome = PagedLoadOutcome.Failed
            }
        } finally {
            // 复位受守卫约束：并发的新一轮刷新在途时，过期的旧调用不得复位其刷新标志
            // 即使协程在 fetch 阶段被取消，也需要把同代标志位复位，防止卡在加载态。
            if (myGeneration == generation) {
                isRefreshing = false
            }
        }
        return outcome
    }

    /**
     * 触底翻页：无下一页或在途时直接返回；成功按 id 去重追加，失败记录 [loadMoreError]，
     * generation 失配（期间发生刷新）的过期结果与错误一律丢弃，也不复位 [isLoadingMore]。
     *
     * @return [PagedLoadOutcome]：Written 表示本轮确实写入了列表（UI-8）。
     */
    suspend fun loadMore(): PagedLoadOutcome {
        val currentNextUrl = nextUrl ?: return PagedLoadOutcome.Skipped
        if (isLoadingMore) return PagedLoadOutcome.Skipped
        // 刷新在途（R-01）：列表仍是刷新前的游标页，续拉会把旧页并入刷新后的列表。
        if (isRefreshing) return PagedLoadOutcome.Skipped
        // 翻页捕获当前代数不递增：刷新路径递增后本任务即失配（RankingScreen.kt:157 语义）。
        val myGeneration = generation
        // 同代内可能有先后两轮翻页（R-03）：请求令牌区分在途标志的归属，
        // 先结束的旧请求不得清除后起请求的在途标志。
        val myToken = ++loadMoreToken
        isLoadingMore = true
        loadMoreError = null
        var outcome = PagedLoadOutcome.Discarded
        try {
            val page = fetch(currentNextUrl)
            if (myGeneration == generation) {
                filterable.append(
                    page.illusts,
                    filterVersionProvider(),
                    isStillValid = { myGeneration == generation },
                )
                // 过滤是挂起闭包（R-02）：期间若发生 reset/刷新，游标与本轮结果态不得写回。
                if (myGeneration == generation) {
                    nextUrl = page.nextUrl
                    outcome = PagedLoadOutcome.Written
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // 追加页过滤失败不得提交原始页或推进游标；保留旧列表与本页游标供 footer 重试。
            if (myGeneration == generation) {
                loadMoreError = error
                outcome = PagedLoadOutcome.Failed
            }
        } finally {
            // 代数与令牌双守卫：过期刷新的旧请求、同代内先结束的旧翻页都不得清除当前在途标志。
            if (myGeneration == generation && myToken == loadMoreToken) {
                isLoadingMore = false
            }
        }
        return outcome
    }

    /**
     * 触底预加载判定（架构审查 UI-2）：五条件守卫与本类过滤后条目数单点判定，
     * 调用方只提供布局上报的末项索引。
     */
    fun shouldPreloadMore(
        lastVisibleItemIndex: Int,
        thresholdItems: Int = AppConstants.Layout.PRELOAD_THRESHOLD_ITEMS,
    ): Boolean = shouldPreloadMore(
        itemCount = filteredIllusts?.size ?: 0,
        hasMore = nextUrl != null,
        isLoadingMore = isLoadingMore,
        hasLoadMoreError = loadMoreError != null,
        lastVisibleItemIndex = lastVisibleItemIndex,
        thresholdItems = thresholdItems,
        isRefreshing = isRefreshing,
    )

    /** footer 三态所需的状态快照（架构审查 UI-3），交给统一 footer 组件渲染。 */
    val footerState: PagingFooterState
        get() = PagingFooterState(
            hasMore = nextUrl != null,
            isLoadingMore = isLoadingMore,
            loadMoreError = loadMoreError,
            hasItems = !filteredIllusts.isNullOrEmpty(),
        )

    /**
     * 过滤版本号变化时对原始列表本地重过滤（零网络成本）。
     * 过滤存储失败时按失败关闭处理：作废可能未反映新规则的列表并写入 [initialError]，
     * 返回 false 交给外层现有重试流程重新加载；取消继续传播。
     * @return true 表示已重过滤；无原始数据或版本未变时返回 false。
     */
    suspend fun refilterIfChanged(): Boolean =
        try {
            filterable.refilterIfChanged(filterVersionProvider())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            reset()
            initialError = error
            false
        }

    /**
     * 跨页恢复（高-5）：快照按 ID 经仓库 illustsCache 回查得到的原始列表恢复，
     * 并恢复下一页 URL；递增 [generation] 作废在途请求并清空残留错误与加载标志；
     * 恢复后首轮 refilterIfChanged() 强制按当前过滤设置重过滤。
     */
    fun restore(illusts: List<Illust>, nextUrl: String?) {
        generation++
        filterable.restoreRaw(illusts)
        this.nextUrl = nextUrl
        this.initialError = null
        this.isRefreshing = false
        this.isLoadingMore = false
        this.loadMoreError = null
    }

    /**
     * 作废当前列表并复位全部分页状态（登录/账号切换场景）：清双列表与 nextUrl/错误/加载标志，
     * 并递增 [generation] 使在途 loadFirst/loadMore 的结果写入与标志复位全部失配丢弃。
     * 后续 loadFirst() 因 filteredIllusts == null 自然重拉首屏。
     */
    fun reset() {
        generation++
        filterable.clear()
        nextUrl = null
        initialError = null
        isRefreshing = false
        isLoadingMore = false
        loadMoreError = null
    }
}
