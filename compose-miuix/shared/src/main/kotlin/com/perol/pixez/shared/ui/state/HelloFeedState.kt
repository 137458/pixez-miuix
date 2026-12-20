package com.perol.pixez.shared.ui.state

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.model.isLoggedIn
import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.data.repository.filterIllustsBySettings
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalIllustRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.components.LocalMainLoginPromptedState
import com.perol.pixez.shared.ui.components.LocalMainTabPageActive
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** 软失效待恢复判定：账号行保留且 refreshToken 非空，但 accessToken 已被置空等待启动静默恢复。 */
internal val AccountPersist?.isPendingSilentRecovery: Boolean
    get() = this != null && accessToken.isBlank() && refreshToken.isNotBlank()

/**
 * 解析推荐页当前应呈现的三态登录标志：
 * - 持有完整凭证时立即判定已登录（true）；
 * - 启动静默恢复进行中且当前尚未拿到完整凭证时保持未决（null），避免首帧抢跑弹窗；
 * - 其余情况判定为未登录（false）。
 */
internal fun resolveHelloFeedLoggedInState(
    account: AccountPersist?,
    isRefreshingSession: Boolean,
): Boolean? = when {
    account.isLoggedIn -> true
    isRefreshingSession -> null
    else -> false
}

/**
 * 根据最新登录态收敛登录引导弹窗状态：
 * - 会话恢复为已登录（true）时强制关闭弹窗；
 * - 仅当当前标签页可见（[isPageActive]）且尚未提示过时，首次确认未登录才弹出一次并消耗标记；
 * - 离屏预加载页保持关闭且不消耗标记，避免多标签同时弹出多个登录框；
 * - 登录态未决（null）期间保持当前弹窗状态。
 */
internal fun resolveLoginDialogOpen(
    currentShowLoginDialog: Boolean,
    hasPromptedLogin: Boolean,
    isLoggedIn: Boolean?,
    isPageActive: Boolean = true,
): Pair<Boolean, Boolean> = when (isLoggedIn) {
    true -> false to hasPromptedLogin
    false -> if (isPageActive && !hasPromptedLogin) true to true else currentShowLoginDialog to hasPromptedLogin
    null -> currentShowLoginDialog to hasPromptedLogin
}

/** 首帧等待启动静默恢复完成：软失效待恢复账号若早于启动自检协程执行，先让渡并等待恢复结束。 */
internal suspend fun awaitFeedInitialSessionSync(accountRepository: AccountRepository) {
    val initialUser = suspendRunCatchingNonCancel { accountRepository.currentAccount() }.getOrNull()
    if (initialUser.isPendingSilentRecovery && !accountRepository.isRefreshingSession.value) {
        yield()
    }
    if (accountRepository.isRefreshingSession.value && !initialUser.isLoggedIn) {
        accountRepository.isRefreshingSession.first { !it }
    }
}

/** 读取当前账号并解析为三态登录状态，供推荐页与动态页共用。 */
internal suspend fun readSyncedFeedSession(
    accountRepository: AccountRepository,
    logTag: String,
): Pair<AccountPersist?, Boolean?> {
    val latestUser = suspendRunCatchingNonCancel { accountRepository.currentAccount() }
        .onFailure { Napier.w(tag = "CurrentAccount", throwable = it) { "加载当前账号失败($logTag)" } }
        .getOrNull()
    val resolved = resolveHelloFeedLoggedInState(
        account = latestUser,
        isRefreshingSession = accountRepository.isRefreshingSession.value,
    )
    return latestUser to resolved
}

/** 主页未登录引导弹窗协调器：结合 [LocalMainTabPageActive] 与 [LocalMainLoginPromptedState] 防重防抢弹。 */
@Composable
internal fun rememberFeedLoginDialogState(isLoggedIn: Boolean?): MutableState<Boolean> {
    val showLoginDialogState = rememberSaveable { mutableStateOf(false) }
    val localPromptedState = rememberSaveable { mutableStateOf(false) }
    val sharedPromptedState = LocalMainLoginPromptedState.current
    val isPageActive = LocalMainTabPageActive.current

    LaunchedEffect(isLoggedIn, isPageActive, sharedPromptedState) {
        val promptedState = sharedPromptedState ?: localPromptedState
        val (nextShow, nextPrompted) = resolveLoginDialogOpen(
            currentShowLoginDialog = showLoginDialogState.value,
            hasPromptedLogin = promptedState.value,
            isLoggedIn = isLoggedIn,
            isPageActive = isPageActive,
        )
        showLoginDialogState.value = nextShow
        promptedState.value = nextPrompted
    }
    return showLoginDialogState
}

/**
 * 推荐页的皮肤无关状态集合：分页状态机、登录态、恢复快照与刷新/翻页动作。
 *
 * MIUIX 与 COUI 两套页面共用本实现，皮肤只替换 UI 壳，不复制业务与竞态逻辑。
 */
internal class HelloFeedState(
    val listState: IllustPagedListState,
    val gridState: LazyStaggeredGridState,
    val isManualRefreshing: Boolean,
    val user: AccountPersist?,
    val isLoggedIn: Boolean?,
    val showLoginDialog: Boolean,
    val refresh: () -> Unit,
    val loadMore: () -> Unit,
    val dismissLoginDialog: () -> Unit,
    val goLogin: () -> Unit,
)

@Composable
internal fun rememberHelloFeedState(
    feedRestore: IllustFeedRestoreCache,
    reselectFlow: Flow<Unit>?,
    onLoginClick: () -> Unit,
): HelloFeedState {
    val repository = LocalIllustRepository.current
    val accountRepository = LocalAccountRepository.current
    val banRepository = LocalBanRepository.current
    val settingsRepository = LocalSettingsRepository.current
    // retryCount 作为 produceState 的 key，手动刷新或点击重试时自增触发重新加载。
    var retryCount by rememberSaveable { mutableIntStateOf(0) }
    var isManualRefreshing by rememberSaveable { mutableStateOf(false) }

    // 登录状态：页面进入时检测一次，未登录显示登录入口。
    var user by remember { mutableStateOf<AccountPersist?>(null) }
    var isLoggedIn by rememberSaveable { mutableStateOf<Boolean?>(null) }

    // 未登录提示弹窗：受活跃页与主页共享标记约束，仅首次未登录时在当前可见页弹出一次。
    val showLoginDialogState = rememberFeedLoginDialogState(isLoggedIn)
    var showLoginDialog by showLoginDialogState
    LaunchedEffect(accountRepository) {
        suspend fun syncSessionState() {
            val (latestUser, resolved) = readSyncedFeedSession(accountRepository, "HelloScreen")
            user = latestUser
            if (resolved != null) {
                isLoggedIn = resolved
                if (resolved) {
                    showLoginDialog = false
                }
            }
        }

        awaitFeedInitialSessionSync(accountRepository)
        syncSessionState()

        coroutineScope {
            launch {
                accountRepository.loginEventFlow.collect {
                    syncSessionState()
                }
            }
            launch {
                accountRepository.isRefreshingSession.collect { refreshing ->
                    if (!refreshing) {
                        syncSessionState()
                    }
                }
            }
        }
    }

    // 过滤被屏蔽作品与画师
    // 统一 UI 状态机（单向数据流 UDF），首帧优先取恢复快照，防止退出详情页返回时白屏闪烁与列表位置重置。
    var forceNextFetch by remember { mutableStateOf(false) }
    val listState = remember {
        IllustPagedListState(
            fetch = { nextUrl ->
                if (isLoggedIn == true) {
                    val response = repository.getRecommendedResponse(
                        nextUrl = nextUrl,
                        forceRefresh = forceNextFetch,
                    )
                    IllustPagedPage(response.illusts, response.nextUrl)
                } else {
                    // 未登录 walkthrough 匿名推荐无分页：nextUrl 恒为 null。
                    val response = repository.getWalkthroughResponse(forceRefresh = forceNextFetch)
                    IllustPagedPage(response.illusts, null)
                }
            },
            filter = { rawIllusts -> banRepository.filterIllustsBySettings(rawIllusts, settingsRepository) },
            filterVersionProvider = { settingsRepository.filterChangeVersion.value },
        ).also { state ->
            feedRestore.snapshot?.let { snapshot ->
                resolveFeedSnapshotIllusts(snapshot, repository::getCachedIllust)?.let { raw ->
                    state.restore(raw, snapshot.nextUrl)
                }
            }
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val gridState = rememberLazyStaggeredGridState()
    val hapticFeedback = LocalHapticFeedback.current

    // 加载或刷新推荐插画数据
    val filterChangeVersion = settingsRepository.filterChangeVersion.collectAsState().value
    // 账号身份跟踪：登录/登出/切号（loginEventFlow 更新 user/isLoggedIn）时作废旧账号列表并重拉首屏。
    // 基线经 rememberSaveable 跨二级页返回保留：返回时 isLoggedIn 已恢复而账号对象尚在异步读回，
    // 若把该瞬态当作切号会清空列表并重新请求，表现为返回后列表刷新。
    var loadedAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var loadedIsLoggedIn by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var accountResolved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isLoggedIn, user, retryCount, filterChangeVersion) {
        val currentAccountId = user?.userId
        when (
            resolveFeedAccountTransition(
                isLoggedIn = isLoggedIn,
                currentAccountId = currentAccountId,
                loadedAccountId = loadedAccountId,
                loadedIsLoggedIn = loadedIsLoggedIn,
                accountResolved = accountResolved,
            )
        ) {
            FeedAccountTransition.Wait -> return@LaunchedEffect
            FeedAccountTransition.Switch -> listState.reset()
            FeedAccountTransition.Initialize, FeedAccountTransition.Keep -> Unit
        }
        loadedAccountId = currentAccountId
        loadedIsLoggedIn = isLoggedIn
        accountResolved = true
        val force = isManualRefreshing
        // 高-3：过滤条件变化且已持有原始列表时，仅对原始列表本地重过滤（零网络），不重新请求。
        if (!force && listState.refilterIfChanged()) {
            return@LaunchedEffect
        }
        if (!force && listState.filteredIllusts != null && listState.initialError == null) {
            return@LaunchedEffect
        }
        forceNextFetch = force
        val outcome = listState.loadFirst(force = force)
        forceNextFetch = false
        // 对齐原实现：请求结束（成功或失败）即复位手动刷新指示。
        isManualRefreshing = false
        // UI-8：写入成功由状态机回报，不再比较列表引用。
        if (outcome == PagedLoadOutcome.Written) {
            listState.rawIllusts?.let { feedRestore.update(it, listState.nextUrl) }
            if (force && gridState.firstVisibleItemIndex > 0) {
                gridState.scrollToItem(0)
            }
        }
    }

    LaunchedEffect(reselectFlow) {
        reselectFlow?.collect {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            if (gridState.firstVisibleItemIndex > 0) {
                gridState.animateScrollToItem(0)
            } else {
                isManualRefreshing = true
                retryCount++
            }
        }
    }

    val refresh: () -> Unit = {
        isManualRefreshing = true
        retryCount++
    }

    return HelloFeedState(
        listState = listState,
        gridState = gridState,
        isManualRefreshing = isManualRefreshing,
        user = user,
        isLoggedIn = isLoggedIn,
        showLoginDialog = showLoginDialog,
        refresh = refresh,
        loadMore = {
            coroutineScope.launch {
                // UI-8：翻页写入成功才写恢复快照；失败/被拒绝/竞态失配都不写。
                if (listState.loadMore() == PagedLoadOutcome.Written) {
                    listState.rawIllusts?.let { feedRestore.update(it, listState.nextUrl) }
                }
            }
        },
        dismissLoginDialog = {
            showLoginDialog = false
        },
        goLogin = {
            showLoginDialog = false
            onLoginClick()
        },
    )
}
