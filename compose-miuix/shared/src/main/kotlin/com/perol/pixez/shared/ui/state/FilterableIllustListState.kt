package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.appendDistinct
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 「原始列表 / 过滤后列表」双列表状态（架构审查 高-3）：
 * 过滤是展示期派生——原始数据保留在 [rawIllusts]，过滤版本号（SettingsRepository.filterChangeVersion）
 * 变化时对原始列表本地重跑过滤（[refilterIfChanged]），零网络成本，屏蔽与过滤开关即时生效。
 *
 * 仅承担过滤链，不承担分页/竞态状态（分页状态机属后续批次 IllustPagedListState）。
 */
class FilterableIllustListState(
    /** 注入的过滤闭包：实现须在每次调用时读取最新过滤设置（如 banRepository.filterIllusts + 当前开关）。 */
    private val filter: suspend (List<Illust>) -> List<Illust>,
    /** 构造时的过滤版本号基线，作为首个版本变化比较基准。 */
    initialFilterVersion: Int,
) {
    /** 过滤前的原始累积列表；无数据（未加载且无跨页快照）时为 null。 */
    var rawIllusts by mutableStateOf<List<Illust>?>(null)
        private set

    /** 过滤后的展示列表。 */
    var filteredIllusts by mutableStateOf<List<Illust>?>(null)
        private set

    /** 当前展示列表所依据的过滤版本号。 */
    var appliedFilterVersion: Int = initialFilterVersion
        private set

    /** 恢复态（restoreRaw）待首轮重过滤标志：过滤设置可能在跨页期间已变化，版本号无从比较。 */
    private var forceRefilterOnNextCheck = false

    /** 过滤/清空/恢复之间的协程边界令牌，防止旧过滤结果在状态失效后回写。 */
    private var mutationToken = 0

    /** 串行化读取原始列表、挂起过滤与提交；清空/恢复仍以令牌立即作废旧写入。 */
    private val mutationMutex = Mutex()

    /**
     * 全量替换原始列表（首屏加载/下拉刷新成功），按 [filterVersion] 过滤。
     *
     * [filter] 是挂起闭包（实现通常要读屏蔽名单），期间调用方可能已切号 [clear]（R-02）：
     * 故写入前两次复查 [isStillValid]，且只有两次复查都通过才一次性提交三个字段，
     * 避免中途失效时留下「原始列表已换、展示列表仍是旧值」的半成品。
     *
     * @param isStillValid 调用方的有效性守卫（如代数是否仍匹配）；返回 false 表示本次写入作废。
     *   无默认值：正确性守卫不设「默认放行」的退路，每个调用点必须显式表态。
     */
    suspend fun replace(
        raw: List<Illust>,
        filterVersion: Int,
        isStillValid: () -> Boolean,
    ) {
        mutationMutex.withLock {
            replaceLocked(raw, filterVersion, isStillValid)
        }
    }

    private suspend fun replaceLocked(
        raw: List<Illust>,
        filterVersion: Int,
        isStillValid: () -> Boolean,
    ) {
        if (!isStillValid()) return
        val myToken = ++mutationToken
        val filtered = filter(raw)
        if (!isStillValid() || myToken != mutationToken) return
        rawIllusts = raw
        appliedFilterVersion = filterVersion
        filteredIllusts = filtered
    }

    /** 追加下一页原始数据（触底翻页成功），按 id 去重合并后按 [filterVersion] 过滤；守卫同 [replace]。 */
    suspend fun append(
        rawPage: List<Illust>,
        filterVersion: Int,
        isStillValid: () -> Boolean,
    ) {
        mutationMutex.withLock {
            if (!isStillValid()) return@withLock
            // 取得串行权后再读取原始列表，避免重过滤按旧列表提交后把新页的合并结果作废。
            replaceLocked(rawIllusts.orEmpty().appendDistinct(rawPage), filterVersion, isStillValid)
        }
    }

    /**
     * 跨页恢复（高-5）：快照经仓库 illustsCache 回查得到的原始列表同时作为原始与展示列表，
     * 并强制下一轮 [refilterIfChanged] 立即按当前设置重过滤——过滤设置可能在跨页期间
     * 已变化（如详情页长按屏蔽、ShieldScreen 开关），而恢复侧的过滤版本号无从比较。
     */
    fun restoreRaw(raw: List<Illust>) {
        mutationToken++
        rawIllusts = raw
        filteredIllusts = raw
        forceRefilterOnNextCheck = true
    }

    /** 清空双列表回到未加载态（null），登录/账号切换时作废旧账号数据；版本号基线由下一次 replace 重写。 */
    fun clear() {
        mutationToken++
        rawIllusts = null
        filteredIllusts = null
        forceRefilterOnNextCheck = false
    }

    /**
     * 过滤版本号变化时对原始列表本地重过滤（零网络成本）；[restoreRaw] 恢复后的首轮
     * 检查即使版本未变也强制执行一次。
     * @return true 表示已重过滤；无原始数据或版本未变时返回 false（调用方可安全早退）。
     */
    suspend fun refilterIfChanged(filterVersion: Int): Boolean = mutationMutex.withLock {
        val raw = rawIllusts ?: return@withLock false
        if (filterVersion == appliedFilterVersion && !forceRefilterOnNextCheck) return@withLock false
        val myToken = ++mutationToken
        val filtered = filter(raw)
        if (myToken != mutationToken || rawIllusts !== raw) return@withLock false
        appliedFilterVersion = filterVersion
        filteredIllusts = filtered
        forceRefilterOnNextCheck = false
        true
    }
}
