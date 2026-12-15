package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.snapshots.Snapshot
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustTag
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.MetaSinglePage
import com.perol.pixez.shared.data.model.isR18
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 高-4 分页状态机断言：generation 竞态守卫 + 复位 isLoadingMore + appendDistinct 去重，
 * 常规组与竞态组两组差异化数据，语义基准为 RankingScreen 版状态机。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IllustPagedListStateTest {

    private fun illust(id: Long, xRestrict: Int = 0): Illust = Illust(
        id = id,
        title = "Illust $id",
        type = "illust",
        imageUrls = ImageUrls(
            squareMedium = "https://example.com/sq.jpg",
            medium = "https://example.com/med.jpg",
            large = "https://example.com/large.jpg",
        ),
        caption = "",
        restrict = 0,
        user = IllustUser(
            id = 1L,
            name = "Artist",
            account = "artist",
            profileImageUrls = IllustProfileImageUrls(medium = "https://example.com/avatar.jpg"),
        ),
        tags = listOf(IllustTag(name = "original")),
        tools = emptyList(),
        createDate = "2026-10-11T00:00:00+09:00",
        pageCount = 1,
        width = 1000,
        height = 1000,
        sanityLevel = 2,
        xRestrict = xRestrict,
        metaSinglePage = MetaSinglePage(originalImageUrl = "https://example.com/orig.jpg"),
        metaPages = emptyList(),
        totalView = 0,
        totalBookmarks = 0,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        illustAIType = 0,
    )

    /** 可变过滤开关，模拟 ShieldScreen 的「隐藏 R-18」开关与 filterChangeVersion 信号。 */
    private class FakeFilterSettings {
        var hideR18 = false
        var version = 0

        suspend fun filter(raw: List<Illust>): List<Illust> =
            if (hideR18) raw.filterNot { it.isR18() } else raw
    }

    /**
     * 可编程假数据源：按请求序号（从 1 计）挂起指定调用以编排竞态时序，
     * 每个测试自建实例，不跨用例共享状态。
     */
    private class FakeIllustSource {
        /** nextUrl → 该页响应；null 键为首页，可覆写以模拟刷新后返回新数据。 */
        val pages = mutableMapOf<String?, IllustPagedPage>()
        private val failures = mutableMapOf<String?, Throwable>()
        private val heldCalls = mutableMapOf<Int, CompletableDeferred<Unit>>()

        /** 已发出的请求参数序列（从首页开始），用于断言「未触发请求」。 */
        val calls = mutableListOf<String?>()

        /** 让第 [callIndex] 次 fetch 挂起，返回放行闸门。 */
        fun hold(callIndex: Int): CompletableDeferred<Unit> {
            val gate = CompletableDeferred<Unit>()
            heldCalls[callIndex] = gate
            return gate
        }

        fun release(callIndex: Int) {
            heldCalls.getValue(callIndex).complete(Unit)
        }

        fun failOn(nextUrl: String?, error: Throwable) {
            failures[nextUrl] = error
        }

        fun clearFailure(nextUrl: String?) {
            failures.remove(nextUrl)
        }

        suspend fun fetch(nextUrl: String?): IllustPagedPage {
            calls.add(nextUrl)
            // 读取但不移除：闸门由 release 完成后继续保留，供断言侧定位
            heldCalls[calls.size]?.await()
            failures[nextUrl]?.let { throw it }
            return pages.getValue(nextUrl)
        }
    }

    private fun newState(
        source: FakeIllustSource,
        settings: FakeFilterSettings,
    ): IllustPagedListState = IllustPagedListState(
        fetch = source::fetch,
        filter = { raw -> settings.filter(raw) },
        filterVersionProvider = { settings.version },
    )

    // ---- 常规组 ----

    @Test
    fun loadFirstSuccessReplacesListAndUpdatesNextUrl() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(
            illusts = listOf(illust(1), illust(2, xRestrict = 1), illust(3)),
            nextUrl = "p1",
        )

        state.loadFirst()

        assertEquals(listOf(1L, 2L, 3L), state.filteredIllusts?.map { it.id })
        assertEquals(listOf(1L, 2L, 3L), state.rawIllusts?.map { it.id })
        assertEquals("p1", state.nextUrl)
        assertNull(state.initialError)
        assertFalse(state.isRefreshing)
        assertEquals(1, state.generation)

        // 差异化第二组数据：force 刷新必须整体替换而非追加，nextUrl 更新为新页签
        settings.hideR18 = true
        settings.version = 1
        source.pages[null] = IllustPagedPage(
            illusts = listOf(illust(9, xRestrict = 1), illust(8)),
            nextUrl = null,
        )
        state.loadFirst(force = true)

        assertEquals(listOf(8L), state.filteredIllusts?.map { it.id })
        assertEquals(listOf(9L, 8L), state.rawIllusts?.map { it.id })
        assertNull(state.nextUrl)
        assertFalse(state.isRefreshing)
        assertEquals(2, state.generation)
    }

    @Test
    fun loadMoreAppendsDistinctAndUpdatesNextUrl() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2), illust(3)), "p2")
        source.pages["p2"] = IllustPagedPage(listOf(illust(3), illust(4)), null)

        state.loadFirst()
        state.loadMore()

        assertEquals(listOf(1L, 2L, 3L), state.rawIllusts?.map { it.id })
        assertEquals("p2", state.nextUrl)

        state.loadMore()

        assertEquals(listOf(1L, 2L, 3L, 4L), state.rawIllusts?.map { it.id })
        assertNull(state.nextUrl)
        assertNull(state.loadMoreError)
        assertFalse(state.isLoadingMore)
    }

    @Test
    fun loadMoreFailureSetsErrorAndResetsLoadingState() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        val pageError = RuntimeException("page fetch failed")
        source.failOn("p1", pageError)

        state.loadFirst()
        state.loadMore()

        assertSame(pageError, state.loadMoreError)
        assertFalse(state.isLoadingMore)
        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })
        assertEquals("p1", state.nextUrl)
        assertNull(state.initialError)
    }

    // ---- reset 组（登录/账号切换作废旧账号数据） ----

    @Test
    fun resetClearsDualListsAndInvalidatesInFlightLoadMore() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), null)
        state.loadFirst()
        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })
        val generationBeforeReset = state.generation

        source.hold(2)
        val loadMoreJob = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        state.reset()

        assertNull(state.rawIllusts)
        assertNull(state.filteredIllusts)
        assertNull(state.nextUrl)
        assertFalse(state.isLoadingMore)
        assertFalse(state.isRefreshing)
        assertNull(state.initialError)
        assertNull(state.loadMoreError)
        assertEquals(generationBeforeReset + 1, state.generation)

        source.release(2)
        loadMoreJob.join()

        // 过期翻页结果不得写入；reset 自身不触发请求（calls 停留在首页 + 翻页两次）
        assertNull(state.rawIllusts)
        assertEquals(2, source.calls.size)
    }

    @Test
    fun loadFirstAfterResetRefetchesInsteadOfEarlyReturn() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), null)
        state.loadFirst()
        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })

        // 模拟换账号后数据源变化：reset 后 loadFirst 必须重新拉取而非早退命中既有列表
        source.pages[null] = IllustPagedPage(listOf(illust(9)), null)
        state.reset()
        state.loadFirst()

        assertEquals(listOf(9L), state.rawIllusts?.map { it.id })
        assertEquals(2, source.calls.size)
    }

    @Test
    fun loadMoreWithoutNextUrlDoesNotFetch() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), null)
        state.loadFirst()
        val callsAfterFirst = source.calls.size

        state.loadMore()

        assertEquals(callsAfterFirst, source.calls.size)
        assertFalse(state.isLoadingMore)
        assertNull(state.loadMoreError)
        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })
    }

    @Test
    fun concurrentLoadMoreWhileLoadingIsRejected() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2), illust(3)), "p2")
        state.loadFirst()

        source.hold(2)
        val first = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        // 翻页在途时重复触发必须被拒绝：不发出第二次请求
        state.loadMore()

        source.release(2)
        first.join()

        assertEquals(2, source.calls.size)
        assertEquals(listOf(1L, 2L, 3L), state.rawIllusts?.map { it.id })
        assertFalse(state.isLoadingMore)
    }

    // ---- 早退组（loadFirst 缓存命中不得作废在途翻页） ----

    @Test
    fun loadFirstEarlyReturnKeepsInFlightLoadMore() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), "p2")
        state.loadFirst()
        val generationBefore = state.generation

        source.hold(2)
        val inFlight = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        // 非 force 且已有数据：早退不得递增 generation、不得复位 isLoadingMore，
        // 否则在途翻页结果会被代数守卫丢弃，而页面并未重新加载。
        assertEquals(PagedLoadOutcome.Skipped, state.loadFirst())
        assertTrue(state.isLoadingMore)
        assertEquals(generationBefore, state.generation)

        source.release(2)
        inFlight.join()

        assertEquals(listOf(1L, 2L), state.rawIllusts?.map { it.id })
        assertEquals(listOf(1L, 2L), state.filteredIllusts?.map { it.id })
        assertEquals("p2", state.nextUrl)
        assertFalse(state.isLoadingMore)
        assertNull(state.loadMoreError)
        // 早退不重新拉取首页
        assertEquals(2, source.calls.size)
    }

    @Test
    fun loadFirstFailureWithoutDataSetsInitialErrorThenRetryRecovers() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        val initialFailure = RuntimeException("network down")
        source.failOn(null, initialFailure)

        state.loadFirst()

        assertSame(initialFailure, state.initialError)
        assertNull(state.filteredIllusts)
        assertFalse(state.isRefreshing)

        // 重试：失败不遗留数据，再次 loadFirst 不得因早退跳过
        source.clearFailure(null)
        source.pages[null] = IllustPagedPage(listOf(illust(5)), "p1")
        state.loadFirst()

        assertNull(state.initialError)
        assertEquals(listOf(5L), state.filteredIllusts?.map { it.id })
        assertEquals("p1", state.nextUrl)
    }

    @Test
    fun loadFirstFailureWithDataKeepsExistingList() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        state.loadFirst()
        val refreshFailure = RuntimeException("refresh failed")
        source.failOn(null, refreshFailure)

        state.loadFirst(force = true)

        // 已有数据时刷新失败不得写入 initialError，旧列表原样保留
        assertNull(state.initialError)
        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })
        assertEquals("p1", state.nextUrl)
        assertFalse(state.isRefreshing)
    }

    // ---- 竞态组 ----

    @Test
    fun inFlightLoadMoreIsRejectedAfterRefreshBumpsGeneration() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), "stale-next")
        state.loadFirst()

        // 旧翻页在途（挂在第 2 次 fetch）
        source.hold(2)
        val staleLoadMore = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        // 刷新递增 generation 并复位 isLoadingMore，返回新首页 [9]
        source.pages[null] = IllustPagedPage(listOf(illust(9)), "p2")
        val refreshed = launch { state.loadFirst(force = true) }
        runCurrent()
        assertFalse(state.isLoadingMore)
        assertEquals(listOf(9L), state.filteredIllusts?.map { it.id })
        assertEquals("p2", state.nextUrl)

        // 放行旧翻页：其结果与错误必须被 generation 守卫整体丢弃
        source.release(2)
        staleLoadMore.join()
        refreshed.join()

        assertEquals(listOf(9L), state.rawIllusts?.map { it.id })
        assertEquals("p2", state.nextUrl)
        assertNull(state.loadMoreError)
        assertFalse(state.isLoadingMore)
        assertNull(state.initialError)
    }

    @Test
    fun concurrentLoadFirstsOlderGenerationDoesNotClobber() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        state.loadFirst()

        // 两次连续刷新并发：分别挂在第 2、3 次 fetch 上
        source.hold(2)
        val older = launch { state.loadFirst(force = true) }
        runCurrent()
        source.pages[null] = IllustPagedPage(listOf(illust(7)), "pB")
        source.hold(3)
        val newer = launch { state.loadFirst(force = true) }
        runCurrent()
        assertTrue(state.isRefreshing)

        // 旧刷新先完成：不得覆写新列表，也不得复位仍在途的新刷新标志
        source.release(2)
        runCurrent()
        older.join()

        assertEquals(listOf(1L), state.rawIllusts?.map { it.id })
        assertEquals("p1", state.nextUrl)
        assertTrue(state.isRefreshing)

        // 新刷新完成后写入结果并复位刷新标志
        source.release(3)
        runCurrent()
        newer.join()

        assertEquals(listOf(7L), state.rawIllusts?.map { it.id })
        assertEquals("pB", state.nextUrl)
        assertFalse(state.isRefreshing)
    }

    // ---- 组合透传 ----

    @Test
    fun pagingFlagsAreComposeSnapshotStates() {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        val observed = mutableSetOf<Any>()
        val snapshot = Snapshot.takeSnapshot(readObserver = { observed.add(it) })
        snapshot.enter {
            state.nextUrl
            state.initialError
            state.isRefreshing
            state.isLoadingMore
            state.loadMoreError
        }
        snapshot.dispose()

        // 五个分页标志必须是五个不同的快照状态对象：UI 在组合期直读
        // （RankingScreen.kt:286-292,326-328 消费方式），普通 var 写入不会触发重组。
        assertEquals(5, observed.size)
    }

    @Test
    fun refilterIfChangedUsesInjectedVersionProvider() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2, xRestrict = 1)), "p1")
        state.loadFirst()
        assertEquals(listOf(1L, 2L), state.filteredIllusts?.map { it.id })

        settings.hideR18 = true
        settings.version = 1

        assertTrue(state.refilterIfChanged())
        assertEquals(listOf(1L), state.filteredIllusts?.map { it.id })
        assertEquals(listOf(1L, 2L), state.rawIllusts?.map { it.id })

        // 版本未变时不得重复过滤
        assertFalse(state.refilterIfChanged())
    }

    @Test
    fun restoreSnapshotThenLoadFirstKeepsSnapshot() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)

        state.restore(listOf(illust(7)), "p9")

        assertEquals(listOf(7L), state.filteredIllusts?.map { it.id })
        assertEquals(listOf(7L), state.rawIllusts?.map { it.id })
        assertEquals("p9", state.nextUrl)

        // 恢复态已有数据且无首屏错误，loadFirst 须早退不覆盖快照
        state.loadFirst()

        assertEquals(0, source.calls.size)
        assertEquals(listOf(7L), state.filteredIllusts?.map { it.id })
        assertEquals("p9", state.nextUrl)
    }

    @Test
    fun loadFirstCancelledResetsIsRefreshing() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.hold(1)

        val job = launch { state.loadFirst() }
        runCurrent()
        assertTrue(state.isRefreshing)

        job.cancel()
        job.join()

        assertFalse(state.isRefreshing, "协程取消后 isRefreshing 必须复位，避免状态永久卡死")
    }

    @Test
    fun loadMoreCancelledResetsIsLoadingMoreAndAllowsRetry() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), null)
        state.loadFirst()

        source.hold(2)
        val job = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        job.cancel()
        job.join()

        assertFalse(state.isLoadingMore, "协程取消后 isLoadingMore 必须复位")
        val retryOutcome = state.loadMore()
        assertEquals(PagedLoadOutcome.Written, retryOutcome, "复位后再次触发 loadMore 应正常写入下一页")
        assertEquals(listOf(1L, 2L), state.filteredIllusts?.map { it.id })
    }

    // ---- 刷新在途（R-01）：旧游标页不得并入刷新后的列表 ----

    @Test
    fun refreshingSuppressesPreloadGuard() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(List(20) { illust(it.toLong()) }, "p1")
        state.loadFirst()
        assertTrue(state.shouldPreloadMore(lastVisibleItemIndex = 19))

        // 强制刷新在途：旧列表仍是 20 条、仍有下一页，但刷新结果未落盘前不得触发预加载
        source.hold(2)
        val refresh = launch { state.loadFirst(force = true) }
        runCurrent()
        assertTrue(state.isRefreshing)
        assertFalse(state.shouldPreloadMore(lastVisibleItemIndex = 19))

        source.release(2)
        refresh.join()
        assertFalse(state.isRefreshing)
        assertTrue(state.shouldPreloadMore(lastVisibleItemIndex = 19))
    }

    @Test
    fun loadMoreReturnsSkippedWhileRefreshing() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(3)), null)
        state.loadFirst()

        source.hold(2)
        val refresh = launch { state.loadFirst(force = true) }
        runCurrent()
        assertTrue(state.isRefreshing)

        // 刷新在途时不得发起翻页：直接 Skipped，且不发出请求
        assertEquals(PagedLoadOutcome.Skipped, state.loadMore())
        assertEquals(2, source.calls.size)
        assertFalse(state.isLoadingMore)

        source.release(2)
        refresh.join()
        assertEquals(2, source.calls.size)
    }

    // ---- 过滤写入复查世代（R-02）：切号在途过滤不得写回 ----

    @Test
    fun resetDuringInFlightReplaceFilterDoesNotWriteBack() = runTest {
        val source = FakeIllustSource()
        val filterGate = CompletableDeferred<Unit>()
        var holdFilter = false
        // 过滤闭包可控挂起：模拟 filter 内部 withContext(IO) 读取黑名单期间的挂起点
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (holdFilter) filterGate.await()
                raw
            },
            filterVersionProvider = { 0 },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        state.loadFirst()
        assertEquals(listOf(1L, 2L), state.rawIllusts?.map { it.id })

        // 换账号首页返回 [7]：过滤挂起期间 reset() 作废旧账号数据
        source.pages[null] = IllustPagedPage(listOf(illust(7)), "pA")
        holdFilter = true
        val refresh = async { state.loadFirst(force = true) }
        runCurrent()
        assertTrue(state.isRefreshing)

        state.reset()
        filterGate.complete(Unit)
        val outcome = refresh.await()

        assertNull(state.rawIllusts, "reset 后旧账号原始列表不得写回")
        assertNull(state.filteredIllusts, "reset 后旧账号展示列表不得写回")
        assertNull(state.nextUrl, "reset 后旧游标不得写回")
        assertEquals(PagedLoadOutcome.Discarded, outcome, "跨挂起点失效的刷新不得报告 Written")
    }

    @Test
    fun resetDuringInFlightAppendFilterDoesNotWriteBack() = runTest {
        val source = FakeIllustSource()
        val filterGate = CompletableDeferred<Unit>()
        var holdFilter = false
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (holdFilter) filterGate.await()
                raw
            },
            filterVersionProvider = { 0 },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(3)), null)
        state.loadFirst()
        assertEquals(listOf(1L, 2L), state.rawIllusts?.map { it.id })

        // 翻页结果已在途、过滤挂起期间 reset()：下一批旧账号数据整批丢弃
        holdFilter = true
        val loadMoreJob = async { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        state.reset()
        filterGate.complete(Unit)
        val outcome = loadMoreJob.await()

        assertNull(state.rawIllusts, "reset 后旧账号下一页不得写回原始列表")
        assertNull(state.filteredIllusts, "reset 后旧账号下一页不得写回展示列表")
        assertNull(state.nextUrl, "reset 后旧游标不得写回")
        assertEquals(PagedLoadOutcome.Discarded, outcome, "跨挂起点失效的翻页不得报告 Written")
    }

    @Test
    fun resetDuringInFlightRefilterDoesNotWriteBack() = runTest {
        val source = FakeIllustSource()
        val filterGate = CompletableDeferred<Unit>()
        var holdFilter = false
        var filterVersion = 0
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (holdFilter) filterGate.await()
                raw
            },
            filterVersionProvider = { filterVersion },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(1), illust(2)), "p1")
        state.loadFirst()

        holdFilter = true
        filterVersion++
        val refilter = async { state.refilterIfChanged() }
        runCurrent()

        state.reset()
        filterGate.complete(Unit)
        val refiltered = refilter.await()

        assertNull(state.filteredIllusts, "reset 后在途本地重过滤不得恢复旧账号展示列表")
        assertNull(state.rawIllusts)
        assertNull(state.nextUrl)
        assertFalse(refiltered, "失效的重过滤不得报告已写入")
    }

    // ---- 同代翻页请求令牌（R-03）----

    @Test
    fun sameGenerationLoadMoreSequenceClearsInFlightFlagEachTime() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), "p2")
        source.pages["p2"] = IllustPagedPage(listOf(illust(3)), null)
        state.loadFirst()
        val generationBefore = state.generation

        // 同代内两轮翻页各持一个请求令牌：每轮结束都必须清掉自己的在途标志
        assertEquals(PagedLoadOutcome.Written, state.loadMore())
        assertFalse(state.isLoadingMore, "第一轮翻页结束必须复位在途标志")
        assertEquals(PagedLoadOutcome.Written, state.loadMore())
        assertFalse(state.isLoadingMore, "第二轮翻页结束必须复位在途标志")

        assertEquals(generationBefore, state.generation, "翻页不递增代数：两轮翻页同代")
        assertEquals(listOf(1L, 2L, 3L), state.rawIllusts?.map { it.id })
    }

    @Test
    fun cancelledLoadMoreDoesNotClearLaterInFlightLoadMoreFlag() = runTest {
        val source = FakeIllustSource()
        val settings = FakeFilterSettings()
        val state = newState(source, settings)
        source.pages[null] = IllustPagedPage(listOf(illust(1)), "p1")
        source.pages["p1"] = IllustPagedPage(listOf(illust(2)), null)
        state.loadFirst()

        source.hold(2)
        val first = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore)

        // 同代内先取消一轮翻页，再起新一轮：新一轮在途标志不得被先结束的请求清掉
        first.cancel()
        source.hold(3)
        val second = launch { state.loadMore() }
        runCurrent()
        assertTrue(state.isLoadingMore, "新一轮翻页在途时在途标志不得被先结束的请求清除")

        source.release(3)
        second.join()
        first.join()

        assertFalse(state.isLoadingMore)
        assertEquals(listOf(1L, 2L), state.rawIllusts?.map { it.id })
        assertNull(state.nextUrl)
    }

    @Test
    fun refilterDuringInFlightAppendKeepsPageAndCursorConsistent() = runTest {
        val source = FakeIllustSource()
        val appendFilterStarted = CompletableDeferred<Unit>()
        val releaseAppendFilter = CompletableDeferred<Unit>()
        var hideR18 = false
        var version = 0
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (raw.any { it.id == 503L }) {
                    appendFilterStarted.complete(Unit)
                    releaseAppendFilter.await()
                }
                if (hideR18) raw.filterNot { it.isR18() } else raw
            },
            filterVersionProvider = { version },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(501L), illust(502L)), "cursor-2")
        source.pages["cursor-2"] = IllustPagedPage(listOf(illust(503L, xRestrict = 1), illust(504L)), "cursor-3")
        state.loadFirst()

        val loading = async { state.loadMore() }
        try {
            withTimeout(5_000) { appendFilterStarted.await() }
            assertTrue(state.isLoadingMore, "第二页正在应用过滤时必须保持在途态")
            hideR18 = true
            version = 1
            val refilter = async { state.refilterIfChanged() }
            yield()
            releaseAppendFilter.complete(Unit)

            assertEquals(PagedLoadOutcome.Written, withTimeout(5_000) { loading.await() })
            assertTrue(withTimeout(5_000) { refilter.await() }, "设置版本变化应触发重过滤")
        } finally {
            releaseAppendFilter.complete(Unit)
            loading.join()
        }

        assertEquals(listOf(501L, 502L, 503L, 504L), state.rawIllusts?.map { it.id }, "游标推进时原始列表必须包含追加的新页")
        assertEquals(listOf(501L, 502L, 504L), state.filteredIllusts?.map { it.id }, "新旧两页都必须按最新设置过滤")
        assertEquals("cursor-3", state.nextUrl)
        assertFalse(state.isLoadingMore)
        assertNull(state.loadMoreError)
    }

    @Test
    fun initialFilterFailureIsRetryableInsteadOfEscaping() = runTest {
        val source = FakeIllustSource()
        var failFilter = true
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (failFilter) throw IllegalStateException("simulated ban list read failure")
                raw
            },
            filterVersionProvider = { 0 },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(601), illust(602)), "cursor-a")

        val outcome = runCatching { state.loadFirst() }.getOrNull()
        assertEquals(PagedLoadOutcome.Failed, outcome, "首屏过滤抛普通异常必须转为加载失败，不能逃逸到调用方")
        assertNull(state.rawIllusts)
        assertNull(state.filteredIllusts)
        assertNull(state.nextUrl)
        assertEquals("simulated ban list read failure", state.initialError?.message)
        assertFalse(state.isRefreshing)

        failFilter = false
        assertEquals(PagedLoadOutcome.Written, state.loadFirst(), "清除过滤故障后必须允许重试首屏")
        assertEquals(listOf(601L, 602L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-a", state.nextUrl)
        assertNull(state.initialError)
        assertEquals(listOf<String?>(null, null), source.calls)
    }

    @Test
    fun loadMoreFilterFailureKeepsCursorAndRetryAppendsFilteredPage() = runTest {
        val source = FakeIllustSource()
        var failNextPageFilter = true
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (failNextPageFilter && raw.any { it.id == 703L }) {
                    throw IllegalStateException("simulated ban list read failure on next page")
                }
                raw.filterNot { it.id == 794L }
            },
            filterVersionProvider = { 0 },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(701), illust(702)), "cursor-b")
        source.pages["cursor-b"] = IllustPagedPage(listOf(illust(703), illust(794)), "cursor-c")
        assertEquals(PagedLoadOutcome.Written, state.loadFirst())
        assertEquals(listOf(701L, 702L), state.filteredIllusts?.map { it.id })

        val failedOutcome = runCatching { state.loadMore() }.getOrNull()
        assertEquals(PagedLoadOutcome.Failed, failedOutcome, "下一页过滤故障必须保留原列表并进入可重试错误态")
        assertEquals(listOf(701L, 702L), state.rawIllusts?.map { it.id })
        assertEquals(listOf(701L, 702L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-b", state.nextUrl, "失败页的游标不得推进")
        assertEquals("simulated ban list read failure on next page", state.loadMoreError?.message)
        assertFalse(state.isLoadingMore)

        failNextPageFilter = false
        assertEquals(PagedLoadOutcome.Written, state.loadMore(), "相同游标重试成功后才可提交并推进")
        assertEquals(listOf(701L, 702L, 703L, 794L), state.rawIllusts?.map { it.id })
        assertEquals(listOf(701L, 702L, 703L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-c", state.nextUrl)
        assertNull(state.loadMoreError)
        assertEquals(listOf(null, "cursor-b", "cursor-b"), source.calls)
    }

    @Test
    fun cancellationDuringInitialFilterStillPropagatesAndAllowsFreshLoad() = runTest {
        val source = FakeIllustSource()
        val filterGate = CompletableDeferred<Unit>()
        var holdFilter = true
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (holdFilter) filterGate.await()
                raw
            },
            filterVersionProvider = { 0 },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(801)), "cursor-d")
        val loading = launch { state.loadFirst() }
        runCurrent()
        assertTrue(state.isRefreshing)

        loading.cancel()
        loading.join()
        assertTrue(loading.isCancelled)
        assertFalse(state.isRefreshing)
        assertNull(state.rawIllusts)
        assertNull(state.filteredIllusts)
        assertNull(state.initialError)

        holdFilter = false
        assertEquals(PagedLoadOutcome.Written, state.loadFirst())
        assertEquals(listOf(801L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-d", state.nextUrl)
    }

    @Test
    fun refilterFailureDiscardsStaleVisibleResultsAndAllowsFreshRetry() = runTest {
        val source = FakeIllustSource()
        var failRefilter = false
        var version = 0
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (failRefilter) throw IllegalStateException("simulated ban reload failure")
                raw.filterNot { it.id % 2L == 0L }
            },
            filterVersionProvider = { version },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(901), illust(902)), "cursor-old")
        assertEquals(PagedLoadOutcome.Written, state.loadFirst())
        assertEquals(listOf(901L), state.filteredIllusts?.map { it.id })
        val generationBefore = state.generation

        failRefilter = true
        version = 1
        val refiltered = runCatching { state.refilterIfChanged() }.getOrNull()
        assertEquals(false, refiltered, "重过滤存储失败必须返回 false 交给外层恢复，不能逃逸到调用方")
        assertEquals(generationBefore + 1, state.generation, "失效的列表必须作废在途工作")
        assertNull(state.rawIllusts)
        assertNull(state.filteredIllusts, "旧过滤结果不得在设置变化后继续展示")
        assertNull(state.nextUrl)
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoadingMore)
        assertEquals("simulated ban reload failure", state.initialError?.message)

        failRefilter = false
        source.pages[null] = IllustPagedPage(listOf(illust(903), illust(904), illust(905)), "cursor-new")
        assertEquals(PagedLoadOutcome.Written, state.loadFirst(), "故障恢复后必须能重新加载而不是卡住")
        assertEquals(listOf(903L, 905L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-new", state.nextUrl)
        assertNull(state.initialError)
        assertEquals(listOf<String?>(null, null), source.calls)
    }

    @Test
    fun restoredUnfilteredSnapshotIsNotExposedWhenInitialRefilterFails() = runTest {
        val source = FakeIllustSource()
        var failRefilter = true
        val version = 4
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (failRefilter) throw IllegalStateException("restored snapshot filter unavailable")
                raw.filterNot { it.id % 2L == 0L }
            },
            filterVersionProvider = { version },
        )
        state.restore(listOf(illust(921), illust(922)), "cursor-restored")
        val generationBefore = state.generation

        val refiltered = runCatching { state.refilterIfChanged() }.getOrNull()
        assertEquals(false, refiltered, "恢复快照的首次强制重过滤失败不得露出未过滤原始列表")
        assertEquals(generationBefore + 1, state.generation)
        assertNull(state.rawIllusts)
        assertNull(state.filteredIllusts)
        assertNull(state.nextUrl)
        assertEquals("restored snapshot filter unavailable", state.initialError?.message)

        failRefilter = false
        source.pages[null] = IllustPagedPage(listOf(illust(923), illust(924)), "cursor-fresh")
        assertEquals(PagedLoadOutcome.Written, state.loadFirst())
        assertEquals(listOf(923L, 924L), state.rawIllusts?.map { it.id }, "旧恢复快照不得在失败后混入新结果")
        assertEquals(listOf(923L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-fresh", state.nextUrl)
        assertEquals(listOf<String?>(null), source.calls)
    }

    @Test
    fun cancellationDuringRefilterPreservesVisibleListAndAllowsLaterFiltering() = runTest {
        val source = FakeIllustSource()
        val filterStarted = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var holdFilter = false
        var hideOdd = false
        var version = 0
        val state = IllustPagedListState(
            fetch = source::fetch,
            filter = { raw ->
                if (holdFilter) {
                    filterStarted.complete(Unit)
                    gate.await()
                }
                if (hideOdd) raw.filterNot { it.id == 931L }
                else raw.filterNot { it.id % 2L == 0L }
            },
            filterVersionProvider = { version },
        )
        source.pages[null] = IllustPagedPage(listOf(illust(931), illust(932)), "cursor-stable")
        assertEquals(PagedLoadOutcome.Written, state.loadFirst())
        assertEquals(listOf(931L), state.filteredIllusts?.map { it.id })

        version = 1
        holdFilter = true
        val refilterJob = launch { state.refilterIfChanged() }
        runCurrent()
        assertTrue(filterStarted.isCompleted)
        refilterJob.cancel()
        refilterJob.join()

        assertTrue(refilterJob.isCancelled)
        assertEquals(listOf(931L, 932L), state.rawIllusts?.map { it.id })
        assertEquals(listOf(931L), state.filteredIllusts?.map { it.id })
        assertEquals("cursor-stable", state.nextUrl)
        assertNull(state.initialError, "取消不能被误报为过滤存储失败")

        holdFilter = false
        hideOdd = true
        assertTrue(state.refilterIfChanged())
        assertEquals(listOf(931L, 932L), state.rawIllusts?.map { it.id })
        assertEquals(listOf(932L), state.filteredIllusts?.map { it.id }, "取消不得阻止后续按新设置重新过滤")
        assertNull(state.initialError)
        assertEquals(listOf<String?>(null), source.calls)
    }
}
