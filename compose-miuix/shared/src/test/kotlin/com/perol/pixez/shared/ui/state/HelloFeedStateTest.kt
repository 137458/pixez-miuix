package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.ui.state.StateTestFixtures.illust
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 推荐页状态算子 [rememberHelloFeedState] 的行为与接线守护。
 *
 * 测试形态：算子为 @Composable 且依赖 LocalIllustRepository / LocalBanRepository / LocalSettingsRepository
 * 等具体仓储类，shared 模块未引入 compose ui-test 依赖，无法驱动组合。故按算子内实际构造复刻
 * [IllustPagedListState]（登录分支透传 nextUrl、未登录 walkthrough 分支恒为 null 无分页、
 * 登录态未判定(null)时不加载），直接驱动真状态机验证游标/去重/失败保留/快照恢复/本地重过滤/切号重置，
 * 另以源码守护锁定算子接线不变。
 */
class HelloFeedStateTest {

    private fun listState(
        fetch: suspend (String?) -> IllustPagedPage,
        filter: suspend (List<Illust>) -> List<Illust> = { it },
        filterVersion: () -> Int = { 0 },
    ): IllustPagedListState = IllustPagedListState(
        fetch = fetch,
        filter = filter,
        filterVersionProvider = filterVersion,
    )

    @Test
    fun `登录态未判定完成时保持未加载且不发起请求`() = runTest {
        val requested = mutableListOf<String?>()
        val state = listState({ nextUrl ->
            requested += nextUrl
            IllustPagedPage(listOf(illust(1)), null)
        })

        // 驱动真实算子：静默恢复进行中且账号无完整凭证 → 登录态未决（HelloFeedState.kt resolveHelloFeedLoggedInState）。
        val undecided = resolveHelloFeedLoggedInState(
            account = null,
            isRefreshingSession = true,
        )
        assertNull(undecided, "静默恢复期间登录态必须保持未决")

        val undecidedTransition = resolveFeedAccountTransition(
            isLoggedIn = undecided,
            currentAccountId = null,
            loadedAccountId = null,
            loadedIsLoggedIn = null,
            accountResolved = false,
        )
        assertEquals(FeedAccountTransition.Wait, undecidedTransition, "登录态未决时页面迁移必须等待")
        if (undecidedTransition != FeedAccountTransition.Wait) state.loadFirst()

        assertNull(state.filteredIllusts, "登录态未判定时不应有列表")
        assertTrue(requested.isEmpty(), "登录态未判定时不得发起请求")
        assertEquals(0, state.generation, "未加载时代数应保持 0")

        // 对照：登录态判定为已登录后，同一状态机必须真正发起首屏请求并推进代数。
        val decided = resolveHelloFeedLoggedInState(
            account = AccountPersist(
                userId = "100",
                userImage = "",
                accessToken = "at",
                refreshToken = "rt",
                deviceToken = "",
                name = "tester",
                account = "tester",
                mailAddress = "t@example.com",
                passWord = "",
                isPremium = 0,
                xRestrict = 0,
                isMailAuthorized = 1,
            ),
            isRefreshingSession = false,
        )
        assertEquals(true, decided, "持有完整凭证应判定为已登录")

        val decidedTransition = resolveFeedAccountTransition(
            isLoggedIn = decided,
            currentAccountId = "100",
            loadedAccountId = null,
            loadedIsLoggedIn = null,
            accountResolved = false,
        )
        assertEquals(FeedAccountTransition.Initialize, decidedTransition, "首次读到账户时应建立基线并加载首屏")
        if (decidedTransition != FeedAccountTransition.Wait) state.loadFirst()

        assertEquals(listOf<String?>(null), requested, "判定完成后必须以 null 游标发起首屏请求")
        assertEquals(1, state.generation, "首屏加载应推进代数")
        assertEquals(listOf(1L), state.filteredIllusts?.map { it.id }, "判定完成后应写入首屏列表")
    }

    @Test
    fun `登录态首屏透传游标，未登录走无分页分支`() = runTest {
        // 数据集一：已登录，服务端返回下一页游标。
        val loggedInRequests = mutableListOf<String?>()
        val loggedIn = listState({ nextUrl ->
            loggedInRequests += nextUrl
            IllustPagedPage(listOf(illust(1), illust(2)), "https://pixiv.net/next?page=2")
        })
        assertEquals(PagedLoadOutcome.Written, loggedIn.loadFirst(), "登录态首屏应写入列表")
        assertEquals(listOf(1L, 2L), loggedIn.filteredIllusts?.map { it.id }, "登录态首屏应展示返回作品")
        assertEquals("https://pixiv.net/next?page=2", loggedIn.nextUrl, "登录态应透传服务端游标")
        assertEquals(PagingFooterPhase.Hidden, loggedIn.footerState.phase, "还有下一页时 footer 应隐藏")
        assertEquals(listOf<String?>(null), loggedInRequests, "首屏必须以 null 游标请求")

        // 数据集二：未登录 walkthrough 匿名推荐，游标恒为 null（无分页）。
        val anonymousRequests = mutableListOf<String?>()
        val anonymous = listState({ nextUrl ->
            anonymousRequests += nextUrl
            IllustPagedPage(listOf(illust(7), illust(8), illust(9)), null)
        })
        assertEquals(PagedLoadOutcome.Written, anonymous.loadFirst(), "未登录首屏也应写入列表")
        assertEquals(listOf(7L, 8L, 9L), anonymous.filteredIllusts?.map { it.id }, "未登录应展示匿名推荐")
        assertNull(anonymous.nextUrl, "未登录分支不得产生下一页游标")
        assertEquals(PagingFooterPhase.NoMore, anonymous.footerState.phase, "无分页时 footer 应为 NoMore")
        assertEquals(PagedLoadOutcome.Skipped, anonymous.loadMore(), "无游标时翻页应早退 Skipped")
        assertEquals(listOf<String?>(null), anonymousRequests, "无游标时不得再发起请求")
    }

    @Test
    fun `翻页按作品 ID 去重追加，失败时保留旧列表与游标`() = runTest {
        val boom = IllegalStateException("network down")
        var failNextPage = false
        val state = listState({ nextUrl ->
            when {
                nextUrl == null -> IllustPagedPage(listOf(illust(1), illust(2)), "https://pixiv.net/next?page=2")
                failNextPage -> throw boom
                else -> IllustPagedPage(listOf(illust(2), illust(3), illust(3)), "https://pixiv.net/next?page=3")
            }
        })
        state.loadFirst()

        failNextPage = true
        assertEquals(PagedLoadOutcome.Failed, state.loadMore(), "翻页失败应回报 Failed")
        assertEquals(listOf(1L, 2L), state.filteredIllusts?.map { it.id }, "翻页失败必须保留旧列表")
        assertEquals("https://pixiv.net/next?page=2", state.nextUrl, "翻页失败不得丢弃游标")
        assertNotNull(state.loadMoreError, "翻页失败应写入 loadMoreError")
        assertTrue(!state.isLoadingMore, "翻页失败后应复位加载态")

        // 边界：同一游标重试成功后，重复 ID 仍应去重且不丢旧数据。
        failNextPage = false
        assertEquals(PagedLoadOutcome.Written, state.loadMore(), "重试成功应回报 Written")
        assertEquals(listOf(1L, 2L, 3L), state.filteredIllusts?.map { it.id }, "重复作品 ID 应去重合并")
        assertEquals("https://pixiv.net/next?page=3", state.nextUrl, "重试成功应推进游标")
        assertNull(state.loadMoreError, "重试成功应清空错误")

        // 边界：把下一页设为失败且列表已存在时，继续失败不改写列表。
        val failing = listState({ nextUrl ->
            if (nextUrl == null) IllustPagedPage(listOf(illust(5)), "https://pixiv.net/next?page=2") else throw boom
        })
        failing.loadFirst()
        failing.loadMore()
        failing.loadMore()
        assertEquals(listOf(5L), failing.filteredIllusts?.map { it.id }, "连续失败不得清空既有列表")
        assertEquals(PagingFooterPhase.Retry, failing.footerState.phase, "失败后 footer 应保留重试入口")
    }

    @Test
    fun `首屏失败写入错误态，已有列表时刷新失败不覆盖旧数据`() = runTest {
        val boom = IllegalStateException("boom")

        val empty = listState({ throw boom })
        assertEquals(PagedLoadOutcome.Failed, empty.loadFirst(), "首屏失败应回报 Failed")
        assertNotNull(empty.initialError, "无旧数据时失败应写入 initialError")
        assertNull(empty.filteredIllusts, "首屏失败不得伪造列表")
        assertTrue(!empty.isRefreshing, "首屏失败后应复位刷新态")

        // 边界：已有数据后强制刷新失败，initialError 不写入（保留旧列表继续展示）。
        var fail = false
        val loaded = listState({ nextUrl ->
            if (fail) throw boom else IllustPagedPage(listOf(illust(1), illust(2)), null)
        })
        loaded.loadFirst()
        fail = true
        assertEquals(PagedLoadOutcome.Failed, loaded.loadFirst(force = true), "强制刷新失败应回报 Failed")
        assertEquals(listOf(1L, 2L), loaded.filteredIllusts?.map { it.id }, "刷新失败必须保留旧列表")
        assertNull(loaded.initialError, "已有列表时失败不得写入 initialError")
    }

    @Test
    fun `恢复快照后无需网络即可展示，并强制按当前过滤设置重过滤`() = runTest {
        var fetchCount = 0
        var filterVersion = 3
        val state = listState(
            fetch = { fetchCount++; IllustPagedPage(listOf(illust(99)), null) },
            filter = { raw -> raw.filterNot { it.xRestrict == 2 } },
            filterVersion = { filterVersion },
        )

        // 复刻算子接线：快照按 ID 经仓库缓存回查后 restore。
        val cached = listOf(illust(1), illust(2, xRestrict = 2), illust(3))
        state.restore(cached, "https://pixiv.net/next?page=2")

        assertEquals(listOf(1L, 2L, 3L), state.filteredIllusts?.map { it.id }, "恢复后应立即有列表（恢复态先等于原始列表）")
        assertEquals("https://pixiv.net/next?page=2", state.nextUrl, "恢复应带回下一页游标")
        assertEquals(0, fetchCount, "恢复本身不得发起网络请求")

        // 恢复态首轮 refilterIfChanged 即使版本号未变也必须强制重过滤。
        assertTrue(state.refilterIfChanged(), "恢复后首轮本地重过滤应返回 true")
        assertEquals(listOf(1L, 3L), state.filteredIllusts?.map { it.id }, "重过滤后屏蔽项应从展示列表剔除")
        assertEquals(listOf(1L, 2L, 3L), state.rawIllusts?.map { it.id }, "重过滤不得改动原始列表")
        assertEquals(0, fetchCount, "本地重过滤不得发起网络请求")

        // 边界：版本号未变且无恢复标志时返回 false（算子据此早退，避免无谓重建）。
        assertTrue(!state.refilterIfChanged(), "版本未变且已重过滤时应返回 false")
        filterVersion = 4
        assertTrue(state.refilterIfChanged(), "过滤版本变化后应再次重过滤")
    }

    @Test
    fun `账号切换重置列表后以新账号身份重拉首屏`() = runTest {
        var account = "A"
        val requested = mutableListOf<String?>()
        val state = listState({ nextUrl ->
            requested += nextUrl
            val ids = if (account == "A") listOf(illust(1), illust(2)) else listOf(illust(8), illust(9))
            IllustPagedPage(ids, "https://pixiv.net/next?page=2")
        })
        state.loadFirst()
        assertEquals(listOf(1L, 2L), state.filteredIllusts?.map { it.id }, "账号 A 应展示 A 的推荐")

        // 复刻算子接线：accountSwitched 时 reset()，随后同一 LaunchedEffect 继续重拉首屏。
        account = "B"
        val accountSwitched = true
        if (accountSwitched) state.reset()
        assertNull(state.filteredIllusts, "切号后列表应清空")
        assertNull(state.rawIllusts, "切号后原始列表应清空")
        assertNull(state.nextUrl, "切号后游标应清空")
        assertEquals(PagingFooterPhase.Hidden, state.footerState.phase, "切号后 footer 应回到隐藏态")

        state.loadFirst()
        assertEquals(listOf(8L, 9L), state.filteredIllusts?.map { it.id }, "重置后应重新拉取新账号首屏")
        assertEquals(listOf<String?>(null, null), requested, "重置后首屏必须以 null 游标重新请求")
    }

    @Test
    fun `算子接线守护：未登录无分页、快照恢复、本地重过滤与切号重置`() {
        val source = StateSourceReader.readUi("state/HelloFeedState.kt")

        assertTrue(
            "IllustPagedPage(response.illusts, null)" in source,
            "未登录 walkthrough 分支必须显式给出 null 游标（匿名推荐无分页）",
        )
        assertTrue(
            "IllustPagedPage(response.illusts, response.nextUrl)" in source,
            "登录分支应透传服务端下一页游标",
        )
        assertTrue(
            "state.restore(raw, snapshot.nextUrl)" in source,
            "首帧应经恢复快照回查原始列表并恢复游标（防白屏闪烁与位置重置）",
        )
        assertTrue(
            "resolveFeedSnapshotIllusts(snapshot, repository::getCachedIllust)" in source,
            "推荐页恢复必须丢弃缺少作品缓存的快照，避免沿旧游标跳过作品",
        )
        assertTrue(
            "if (!force && listState.refilterIfChanged()) {" in source,
            "过滤版本变化时应本地重过滤并提前返回（零网络）",
        )
        assertTrue(
            "resolveFeedAccountTransition(" in source,
            "账号身份迁移必须走统一算子，避免把返回页面时账号尚未读回的瞬态误判为切号",
        )
        assertTrue(
            "FeedAccountTransition.Switch -> listState.reset()" in source,
            "切号时必须重置分页状态机",
        )
        assertTrue(
            "FeedAccountTransition.Wait -> return@LaunchedEffect" in source,
            "登录态/账号身份未就绪时不得改动列表",
        )
        assertTrue(
            "feedRestore.update(it, listState.nextUrl)" in source,
            "仅写入成功时才更新恢复快照，并携带最新游标",
        )
        assertTrue(
            "banRepository.filterIllustsBySettings(rawIllusts, settingsRepository)" in source,
            "过滤链应注入屏蔽设置过滤，而非在页面内手写",
        )
        assertTrue(
            "accountRepository.isRefreshingSession" in source,
            "HelloFeedState 必须等待 AccountRepository 静默恢复状态，避免首帧误判",
        )
        assertTrue(
            "resolveHelloFeedLoggedInState(" in source && "resolveLoginDialogOpen(" in source,
            "HelloFeedState 应走统一的登录态与弹窗收敛辅助函数",
        )
    }

    @Test
    fun `软失效账号在静默恢复期间保持登录态未决且不首帧弹窗，恢复后自动关闭登录弹窗`() {
        val softExpiredAccount = AccountPersist(
            userId = "100",
            userImage = "",
            accessToken = "",
            refreshToken = "rt-valid",
            deviceToken = "",
            name = "tester",
            account = "tester",
            mailAddress = "t@example.com",
            passWord = "",
            isPremium = 0,
            xRestrict = 0,
            isMailAuthorized = 1,
        )
        val recoveredAccount = softExpiredAccount.copy(accessToken = "at-fresh", refreshToken = "rt-fresh")

        assertTrue(softExpiredAccount.isPendingSilentRecovery, "仅 accessToken 为空且 refreshToken 非空属于软失效待恢复")
        assertFalse(recoveredAccount.isPendingSilentRecovery, "已持完整凭证不再属于待恢复")
        assertFalse(softExpiredAccount.copy(refreshToken = "").isPendingSilentRecovery, "双空不属于静默恢复")

        // 1. 静默恢复进行中：首帧保持 null，不弹登录框。
        val duringRefresh = resolveHelloFeedLoggedInState(
            account = softExpiredAccount,
            isRefreshingSession = true,
        )
        assertNull(duringRefresh, "静默恢复期间不得把软失效账号直接判为未登录")
        val (showDuringRefresh, promptedDuringRefresh) = resolveLoginDialogOpen(
            currentShowLoginDialog = false,
            hasPromptedLogin = false,
            isLoggedIn = duringRefresh,
        )
        assertFalse(showDuringRefresh, "静默恢复期间首帧不得弹出登录弹窗")
        assertFalse(promptedDuringRefresh, "未实际弹窗前不得消耗一次性弹窗标记")

        // 2. 静默恢复成功：转为 true，即使登录弹窗曾处于打开状态也必须自动关闭。
        val afterSuccess = resolveHelloFeedLoggedInState(
            account = recoveredAccount,
            isRefreshingSession = false,
        )
        assertEquals(true, afterSuccess)
        val (showAfterSuccess, _) = resolveLoginDialogOpen(
            currentShowLoginDialog = true,
            hasPromptedLogin = true,
            isLoggedIn = afterSuccess,
        )
        assertFalse(showAfterSuccess, "会话恢复成功后必须自动关闭已打开的登录弹窗")

        // 3. 静默恢复结束仍无有效凭证：此时才转为 false 并触发一次登录提示。
        val afterFailure = resolveHelloFeedLoggedInState(
            account = softExpiredAccount,
            isRefreshingSession = false,
        )
        assertEquals(false, afterFailure)
        val (showAfterFailure, promptedAfterFailure) = resolveLoginDialogOpen(
            currentShowLoginDialog = false,
            hasPromptedLogin = false,
            isLoggedIn = afterFailure,
        )
        assertTrue(showAfterFailure, "静默恢复结束仍未登录时应提示登录")
        assertTrue(promptedAfterFailure)
    }

    @Test
    fun `离屏页在未登录时不弹出登录弹窗也不消耗一次性标记，仅活跃页触发一次`() {
        // 1. 离屏页（如 HorizontalPager 预组合的动态页）：即使已判定未登录也不得抢弹，也不消耗标记。
        val (offscreenShow, offscreenPrompted) = resolveLoginDialogOpen(
            currentShowLoginDialog = false,
            hasPromptedLogin = false,
            isLoggedIn = false,
            isPageActive = false,
        )
        assertFalse(offscreenShow, "离屏页不得在未登录时主动弹出登录弹窗")
        assertFalse(offscreenPrompted, "离屏页未实际弹窗前不得消耗提示标记")

        // 2. 当前可见页（如首页推荐页）：首次检测到未登录时弹出一次并标记已提示。
        val (activeShow, activePrompted) = resolveLoginDialogOpen(
            currentShowLoginDialog = false,
            hasPromptedLogin = offscreenPrompted,
            isLoggedIn = false,
            isPageActive = true,
        )
        assertTrue(activeShow, "活跃页首次未登录应弹出一次登录弹窗")
        assertTrue(activePrompted, "活跃页弹窗后应标记为已提示")

        // 3. 同一主页下另一页变为可见（共享标记已消费）：不再重复弹出。
        val (secondTabShow, secondTabPrompted) = resolveLoginDialogOpen(
            currentShowLoginDialog = false,
            hasPromptedLogin = activePrompted,
            isLoggedIn = false,
            isPageActive = true,
        )
        assertFalse(secondTabShow, "同一次未登录会话中已提示过时不得重复弹出第二个弹窗")
        assertTrue(secondTabPrompted)

        // 4. 离屏后再次收到已登录事件时仍应关闭已有弹窗。
        val (reloginShow, _) = resolveLoginDialogOpen(
            currentShowLoginDialog = true,
            hasPromptedLogin = true,
            isLoggedIn = true,
            isPageActive = false,
        )
        assertFalse(reloginShow, "登录后无论页面是否激活都必须关闭登录弹窗")
    }
}
