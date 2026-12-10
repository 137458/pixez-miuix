package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.model.UserDetail
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.repository.BookmarkRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.data.repository.UserRepository
import com.perol.pixez.shared.platform.IllustClipboard
import com.perol.pixez.shared.platform.IllustShare
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalBookmarkRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.LocalUserRepository
import com.perol.pixez.shared.ui.components.BlurredBar
import com.perol.pixez.shared.ui.navigation.animation.ProvideTransitionViewportScope
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.actionFailureMessage
import com.perol.pixez.shared.ui.components.buildUserCopyInfo
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.runClipboardShare
import com.perol.pixez.shared.ui.mirrorInRtl
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.GridScrollPosition
import com.perol.pixez.shared.ui.state.UserDetailPageState
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import com.perol.pixez.shared.ui.components.LiquidGlassSegmentedBar
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 用户详情页：头部信息 + 「作品 / 收藏」Tab 切换。
 */
@Composable
fun UserDetailScreen(
    userId: Long,
    pageState: UserDetailPageState,
    onBack: () -> Unit,
    onIllustClick: (Long) -> Unit,
    onFollowListClick: (Long) -> Unit,
    onFollowerListClick: (Long) -> Unit,
    onRelatedUsersClick: ((Long) -> Unit)? = null,
    onUserNovelsClick: ((Long, String) -> Unit)? = null,
    initialTab: Int = 0,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val repository = LocalUserRepository.current
    val bookmarkRepository = LocalBookmarkRepository.current
    val banRepository = LocalBanRepository.current
    val settingsRepository = LocalSettingsRepository.current
    val accountRepository = LocalAccountRepository.current
    // 重试计数，作为 produceState 的 key 触发用户资料重新加载。
    var retryCount by rememberSaveable(userId) { mutableIntStateOf(0) }
    val strings = LocalStrings.current

    val currentAccountState = produceState<AccountPersist?>(initialValue = null, accountRepository) {
        value = suspendRunCatchingNonCancel { accountRepository.currentAccount() }
            .onFailure { Napier.w(tag = "CurrentAccount", throwable = it) { "加载当前账号失败(UserDetailScreen)" } }
            .getOrNull()
        accountRepository.loginEventFlow.collect {
            value = suspendRunCatchingNonCancel { accountRepository.currentAccount() }
                .onFailure { Napier.w(tag = "CurrentAccount", throwable = it) { "登录事件后加载当前账号失败(UserDetailScreen)" } }
                .getOrNull()
        }
    }
    val isCurrentUser = remember(currentAccountState.value, userId) {
        val currentId = currentAccountState.value?.userId?.toLongOrNull()
        currentId != null && currentId == userId
    }

    // 用户资料加载失败时整页进入错误态；成功后再展示 Tab 内容。
    // 个人收藏页返回空白修复：初值取保留状态里的最近资料，栈换层重建组合后首帧即渲染内容，
    // 出栈收回动画的落点因此不会落到加载占位上。
    val detailState = produceState<Result<UserDetail>?>(
        initialValue = pageState.userDetail?.let { Result.success(it) },
        userId,
        repository,
        retryCount,
    ) {
        // 当前处于 produceState 挂起上下文，需要调用挂起函数，使用 suspendRunCatchingNonCancel 捕获异常并保留取消语义。
        val loaded = suspendRunCatchingNonCancel { repository.getUserDetail(userId) }
        val cached = pageState.userDetail
        if (loaded.isSuccess) {
            pageState.userDetail = loaded.getOrNull()
            value = loaded
        } else {
            // 重建后回源失败时沿用已展示过的资料，避免整页退回错误态。
            value = cached?.let { Result.success(it) } ?: loaded
        }
    }

    val result = detailState.value
    val userDetail = result?.getOrNull()
    var isFollowed by rememberSaveable(userDetail) {
        mutableStateOf(userDetail?.user?.isFollowed ?: false)
    }
    // 进行中标志使用 remember 而非 rememberSaveable：进程恢复后协程不会恢复，避免关注按钮被永久禁用。
    var isFollowLoading by remember { mutableStateOf(false) }
    var followError by rememberSaveable { mutableStateOf<String?>(null) }
    val toastSink = LocalToastSink.current
    var isManualRefreshing by rememberSaveable { mutableStateOf(false) }
    val clipboard = remember { IllustClipboard() }
    val share = remember { IllustShare() }
    val coroutineScope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()

    val triggerManualRefresh: () -> Unit = {
        isManualRefreshing = true
        retryCount++
    }

    LaunchedEffect(result) {
        if (result != null) {
            isManualRefreshing = false
        }
    }

    // 「更多操作」下拉菜单项：相关画师 / 用户小说 / 复制信息 / 复制链接 / 分享链接。
    // remember 保留在主入口作用域，菜单项通过参数下发给顶栏子组件。
    val moreEntry = remember(userDetail, onRelatedUsersClick, onUserNovelsClick) {
        userDetail?.let { detail ->
            buildUserMoreDropdownEntry(
                strings = strings,
                detail = detail,
                clipboard = clipboard,
                share = share,
                onRelatedUsersClick = onRelatedUsersClick,
                onUserNovelsClick = onUserNovelsClick,
                onToast = toastSink,
            )
        }
    }

    // 关注 / 取关操作，由内容区回调触发。
    val onFollowToggle: (UserDetail) -> Unit = { detail ->
        if (!isFollowLoading) {
            coroutineScope.launch {
                try {
                    isFollowLoading = true
                    followError = null
                    suspendRunCatchingNonCancel {
                        if (isFollowed) {
                            bookmarkRepository.unfollowUser(detail.user.id)
                        } else {
                            bookmarkRepository.followUser(detail.user.id)
                        }
                    }.onSuccess {
                        isFollowed = !isFollowed
                    }.onFailure { e ->
                        val err = actionFailureMessage(strings.follow, e, strings)
                        followError = err
                        toastSink(ToastData(err, ToastType.Error))
                    }
                } finally {
                    isFollowLoading = false
                }
            }
        }
    }

    ProvideTransitionViewportScope {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            UserDetailTopAppBar(
                title = userDetail?.user?.name ?: "",
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                moreEntry = moreEntry,
                onBack = onBack,
                onRefresh = triggerManualRefresh,
                strings = strings,
            )
        },
    ) { paddingValues ->
        UserDetailContent(
            userId = userId,
            pageState = pageState,
            result = result,
            userDetail = userDetail,
            isCurrentUser = isCurrentUser,
            isFollowed = isFollowed,
            isFollowLoading = isFollowLoading,
            isManualRefreshing = isManualRefreshing,
            initialTab = initialTab,
            paddingValues = paddingValues,
            scrollBehavior = scrollBehavior,
            backdrop = backdrop,
            bookmarkRepository = bookmarkRepository,
            repository = repository,
            banRepository = banRepository,
            settingsRepository = settingsRepository,
            onFollowToggle = onFollowToggle,
            onFollowListClick = onFollowListClick,
            onFollowerListClick = onFollowerListClick,
            onIllustClick = onIllustClick,
            onRefresh = triggerManualRefresh,
        )
    }
    }
}

/**
 * 构建用户页「更多操作」下拉菜单项：复制信息 / 复制链接 / 分享链接。
 *
 * @param onToast 操作结果提示回调，由调用方给出显式 [ToastData]
 */
private fun buildUserMoreDropdownEntry(
    strings: AppStrings,
    detail: UserDetail,
    clipboard: IllustClipboard,
    share: IllustShare,
    onRelatedUsersClick: ((Long) -> Unit)? = null,
    onUserNovelsClick: ((Long, String) -> Unit)? = null,
    onToast: (ToastData) -> Unit,
): DropdownEntry = DropdownEntry(
    items = buildList {
        if (onRelatedUsersClick != null) {
            add(
                DropdownItem(
                    text = strings.relatedUsers,
                    onClick = { onRelatedUsersClick(detail.user.id) },
                )
            )
        }
        if (onUserNovelsClick != null) {
            add(
                DropdownItem(
                    text = strings.userNovels,
                    onClick = { onUserNovelsClick(detail.user.id, detail.user.name) },
                )
            )
        }
        add(
            DropdownItem(
                text = strings.menuCopyInfo,
                onClick = {
                    runClipboardShare(
                        success = ToastData(strings.copiedToClipboard, ToastType.Success),
                        failurePrefix = "${strings.copy}${strings.failedSuffix}",
                        onToast = onToast,
                    ) { clipboard.copy(buildUserCopyInfo(detail)) }
                }
            )
        )
        add(
            DropdownItem(
                text = strings.menuCopyLink,
                onClick = {
                    runClipboardShare(
                        success = ToastData(strings.copiedToClipboard, ToastType.Success),
                        failurePrefix = "${strings.copy}${strings.failedSuffix}",
                        onToast = onToast,
                    ) { clipboard.copy(AppConstants.Urls.pixivUserUrl(detail.user.id)) }
                }
            )
        )
        add(
            DropdownItem(
                text = strings.menuShareLink,
                onClick = {
                    runClipboardShare(
                        success = ToastData(strings.share, ToastType.Success),
                        failurePrefix = "${strings.share}${strings.failedSuffix}",
                        onToast = onToast,
                    ) { share.share(AppConstants.Urls.pixivUserUrl(detail.user.id), detail.user.name) }
                }
            )
        )
    }
)

/**
 * 用户详情页顶栏：返回、手动刷新与「更多操作」下拉菜单。
 */
@Composable
private fun UserDetailTopAppBar(
    title: String,
    backdrop: LayerBackdrop?,
    scrollBehavior: ScrollBehavior,
    moreEntry: DropdownEntry?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    strings: AppStrings,
) {
    val colorScheme = MiuixTheme.colorScheme
    BlurredBar(
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
    ) {
        TopAppBar(
            title = title,
            scrollBehavior = scrollBehavior,
            color = if (backdrop != null) Color.Transparent else colorScheme.surface,
            navigationIcon = {
                TooltipBox(text = strings.back) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = strings.back,
                            modifier = Modifier.mirrorInRtl(),
                        )
                    }
                }
            },
            actions = {
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = strings.refresh,
                    )
                }
                if (moreEntry != null) {
                    TooltipBox(text = strings.menuMoreActions) {
                        OverlayIconDropdownMenu(
                            entry = moreEntry,
                        ) {
                            Icon(
                                imageVector = MiuixIcons.More,
                                contentDescription = strings.menuMoreActions,
                            )
                        }
                    }
                }
            },
        )
    }
}

/**
 * 用户详情页主体内容区：处理加载 / 错误 / 成功（Tab 内容）三态，并承载 Toast 提示。
 */
@Composable
private fun UserDetailContent(
    userId: Long,
    pageState: UserDetailPageState,
    result: Result<UserDetail>?,
    userDetail: UserDetail?,
    isCurrentUser: Boolean,
    isFollowed: Boolean,
    isFollowLoading: Boolean,
    isManualRefreshing: Boolean,
    initialTab: Int,
    paddingValues: PaddingValues,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    bookmarkRepository: BookmarkRepository,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    onFollowToggle: (UserDetail) -> Unit,
    onFollowListClick: (Long) -> Unit,
    onFollowerListClick: (Long) -> Unit,
    onIllustClick: (Long) -> Unit,
    onRefresh: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val toastSink = LocalToastSink.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.surface)
            .blurBackdropSource(backdrop),
    ) {
        when {
            result == null -> LoadingPlaceholder(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            )
            result.isSuccess && userDetail != null -> {
                UserDetailTabContent(
                    userId = userId,
                    pageState = pageState,
                    userDetail = userDetail,
                    isCurrentUser = isCurrentUser,
                    isFollowed = isFollowed,
                    isFollowLoading = isFollowLoading,
                    onFollowClick = { onFollowToggle(userDetail) },
                    onFollowListClick = { onFollowListClick(userDetail.user.id) },
                    onFollowerListClick = { onFollowerListClick(userDetail.user.id) },
                    onIllustClick = onIllustClick,
                    repository = repository,
                    banRepository = banRepository,
                    settingsRepository = settingsRepository,
                    initialTab = initialTab,
                    topPadding = paddingValues.calculateTopPadding(),
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isManualRefreshing,
                    onRefresh = onRefresh,
                    onToast = toastSink,
                )
            }
            else -> ErrorPlaceholder(
                error = result.exceptionOrNull(),
                onRetry = onRefresh,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
            )
        }
    }
}

/**
 * 用户详情页 Tab 内容：作品 / 收藏。
 */
@Composable
private fun UserDetailTabContent(
    userId: Long,
    pageState: UserDetailPageState,
    userDetail: UserDetail,
    isCurrentUser: Boolean,
    isFollowed: Boolean,
    isFollowLoading: Boolean,
    onFollowClick: () -> Unit,
    onFollowListClick: () -> Unit,
    onFollowerListClick: () -> Unit,
    onIllustClick: (Long) -> Unit,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    initialTab: Int = 0,
    topPadding: Dp = 0.dp,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onToast: (ToastData) -> Unit = {},
) {
    val strings = LocalStrings.current
    var selectedTabIndex by rememberSaveable(userId, initialTab) { mutableIntStateOf(initialTab) }
    // 两个 Tab 各自组合一份头部，记录上一次下标让首次出现的头部指示器从旧位置滑入。
    var previousTabIndex by rememberSaveable(userId) { mutableIntStateOf(selectedTabIndex) }
    val tabs = listOf(strings.userWorkTab, strings.userBookmarkTab)

    // 保留状态里的滚动位置用作初值：重建组合后网格回到离开时的位置，与出栈收回动画的落点一致。
    val worksGridState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = pageState.worksScroll.index,
        initialFirstVisibleItemScrollOffset = pageState.worksScroll.offset,
    )
    val bookmarksGridState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = pageState.bookmarksScroll.index,
        initialFirstVisibleItemScrollOffset = pageState.bookmarksScroll.offset,
    )

    // 组合销毁（栈换层）时回写滚动位置；重建时由上面的初值播种。
    DisposableEffect(worksGridState, bookmarksGridState, pageState) {
        onDispose {
            pageState.worksScroll = GridScrollPosition(
                index = worksGridState.firstVisibleItemIndex,
                offset = worksGridState.firstVisibleItemScrollOffset,
            )
            pageState.bookmarksScroll = GridScrollPosition(
                index = bookmarksGridState.firstVisibleItemIndex,
                offset = bookmarksGridState.firstVisibleItemScrollOffset,
            )
        }
    }

    var worksLoadedOnce by rememberSaveable(userId) { mutableStateOf(selectedTabIndex == 0) }
    var bookmarksLoadedOnce by rememberSaveable(userId) { mutableStateOf(selectedTabIndex == 1) }

    LaunchedEffect(selectedTabIndex) {
        if (selectedTabIndex == 0) worksLoadedOnce = true
        if (selectedTabIndex == 1) bookmarksLoadedOnce = true
    }

    val isCurrentListAtTop by remember(selectedTabIndex) {
        derivedStateOf {
            if (selectedTabIndex == 0) {
                worksGridState.firstVisibleItemIndex == 0 && worksGridState.firstVisibleItemScrollOffset == 0
            } else {
                bookmarksGridState.firstVisibleItemIndex == 0 && bookmarksGridState.firstVisibleItemScrollOffset == 0
            }
        }
    }

    LaunchedEffect(selectedTabIndex, isCurrentListAtTop) {
        if (isCurrentListAtTop) {
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
        }
    }

    val headerContent: @Composable () -> Unit = {
        UserDetailTabHeader(
            userDetail = userDetail,
            isCurrentUser = isCurrentUser,
            isFollowed = isFollowed,
            isFollowLoading = isFollowLoading,
            onFollowClick = onFollowClick,
            onFollowListClick = onFollowListClick,
            onFollowerListClick = onFollowerListClick,
            onIllustClick = onIllustClick,
            onToast = onToast,
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            initialSelectedIndex = previousTabIndex,
            onTabSelected = { index ->
                if (index != selectedTabIndex) previousTabIndex = selectedTabIndex
                selectedTabIndex = index
            },
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        // 作品 Tab（保持组合生命周期，切换不销毁、不重新加载）
        val isWorksActive = selectedTabIndex == 0
        if (isWorksActive || worksLoadedOnce) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isWorksActive) 1f else 0f
                        translationX = if (isWorksActive) 0f else 100000f
                    }
                    .then(if (!isWorksActive) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                UserWorksTab(
                    userId = userId,
                    pageState = pageState,
                    header = headerContent,
                    gridState = worksGridState,
                    onIllustClick = onIllustClick,
                    repository = repository,
                    banRepository = banRepository,
                    settingsRepository = settingsRepository,
                    topPadding = topPadding,
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isRefreshing && isWorksActive,
                    onRefresh = onRefresh,
                )
            }
        }

        // 收藏 Tab（保持组合生命周期，切换不销毁、不重新加载）
        val isBookmarksActive = selectedTabIndex == 1
        if (isBookmarksActive || bookmarksLoadedOnce) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isBookmarksActive) 1f else 0f
                        translationX = if (isBookmarksActive) 0f else 100000f
                    }
                    .then(if (!isBookmarksActive) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                UserBookmarksTab(
                    userId = userId,
                    pageState = pageState,
                    isCurrentUser = isCurrentUser,
                    header = headerContent,
                    gridState = bookmarksGridState,
                    onIllustClick = onIllustClick,
                    repository = repository,
                    banRepository = banRepository,
                    settingsRepository = settingsRepository,
                    topPadding = topPadding,
                    scrollBehavior = scrollBehavior,
                    isRefreshing = isRefreshing && isBookmarksActive,
                    onRefresh = onRefresh,
                )
            }
        }
    }
}

/**
 * 用户详情页头部组合：资料区 [UserProfileHeader] 与「作品 / 收藏」Tab 行。
 */
@Composable
private fun UserDetailTabHeader(
    userDetail: UserDetail,
    isCurrentUser: Boolean,
    isFollowed: Boolean,
    isFollowLoading: Boolean,
    onFollowClick: () -> Unit,
    onFollowListClick: () -> Unit,
    onFollowerListClick: () -> Unit,
    onIllustClick: (Long) -> Unit,
    onToast: (ToastData) -> Unit,
    tabs: List<String>,
    selectedTabIndex: Int,
    initialSelectedIndex: Int,
    onTabSelected: (Int) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        UserProfileHeader(
            userDetail = userDetail,
            isCurrentUser = isCurrentUser,
            isFollowed = isFollowed,
            isLoading = isFollowLoading,
            onFollowClick = onFollowClick,
            onFollowListClick = onFollowListClick,
            onFollowerListClick = onFollowerListClick,
            onIllustClick = onIllustClick,
            onToast = onToast,
        )
        LiquidGlassSegmentedBar(
            tabs = tabs,
            selectedIndex = selectedTabIndex,
            onSelected = onTabSelected,
            backdrop = null,
            initialSelectedIndex = initialSelectedIndex,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}