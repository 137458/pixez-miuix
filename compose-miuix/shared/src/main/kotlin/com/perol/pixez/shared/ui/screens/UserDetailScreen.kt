package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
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
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalBackdrop
import com.perol.pixez.shared.ui.components.MiuixGlassTabRow
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.UserDetailCollapsibleLayout
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.actionFailureMessage
import com.perol.pixez.shared.ui.components.buildUserCopyInfo
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.resolveGridTopScrollPx
import com.perol.pixez.shared.ui.components.runClipboardShare
import com.perol.pixez.shared.ui.mirrorInRtl
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.GridScrollPosition
import com.perol.pixez.shared.ui.state.UserDetailHeaderCollapseState
import com.perol.pixez.shared.ui.state.UserDetailPageState
import com.perol.pixez.shared.ui.state.resolveBlurredBarHeightPx
import com.perol.pixez.shared.ui.state.resolveUserDetailContentOffset
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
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
    CompositionLocalProvider(LocalBackdrop provides backdrop) {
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
    var showMoreMenu by rememberSaveable { mutableStateOf(false) }
    // 「更多」按钮在窗口坐标下的边界：玻璃菜单以它的下沿为展开起点，由按钮布局时回填。
    var moreAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    Box(modifier = Modifier.fillMaxWidth()) {
        GlassTopAppBar(
            title = title,
            scrollBehavior = scrollBehavior,
            backdrop = backdrop,
            // 用户资料与标签共用下方的动态模糊层，顶栏只绘制标题和操作按钮。
            backgroundAlpha = { if (backdrop != null) 0f else 1f },
            modifier = Modifier.transitionTopBarOccluder(),
            navigationIcon = {
                TooltipBox(text = strings.back) {
                    GlassIconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = strings.back,
                            modifier = Modifier.mirrorInRtl(),
                        )
                    }
                }
            },
            actions = {
                GlassIconButton(onClick = onRefresh) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                        contentDescription = strings.refresh,
                    )
                }
                if (moreEntry != null) {
                    // 按钮布局时回填窗口边界，玻璃菜单据此定位。
                    TooltipBox(
                        text = strings.menuMoreActions,
                        modifier = Modifier.onGloballyPositioned { moreAnchorBounds = it.boundsInWindow() },
                    ) {
                        GlassIconButton(onClick = { showMoreMenu = true }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                contentDescription = strings.menuMoreActions,
                            )
                        }
                    }
                }
            },
        )
        if (moreEntry != null) {
            // 顶栏槽位只有顶栏高度，不能作为弹层宿主：菜单挂到 Scaffold 的弹层宿主（整页、窗口原点）。
            val menuMounted = remember { mutableStateOf(false) }
            LaunchedEffect(showMoreMenu) {
                if (showMoreMenu) {
                    menuMounted.value = true
                } else {
                    // 等玻璃弹层收起动画结束后再卸载宿主。
                    delay(400)
                    menuMounted.value = false
                }
            }
            MiuixPopupUtils.PopupLayout(
                visible = menuMounted,
                enableWindowDim = false,
                enableBackHandler = false,
                enterTransition = EnterTransition.None,
                exitTransition = ExitTransition.None,
                renderInRootScaffold = false,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    GlassDropdownPopup(
                        show = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        // 库按锚点上沿对齐面板：把锚点上沿下移到按钮底边，菜单即紧贴按钮下方并右对齐。
                        anchorBounds = moreAnchorBounds.copy(top = moreAnchorBounds.bottom),
                        backdrop = backdrop,
                    ) {
                        moreEntry.items.forEach { item ->
                            GlassPopupItem(
                                text = item.text,
                                summary = item.summary,
                                enabled = item.enabled,
                                onClick = {
                                    showMoreMenu = false
                                    item.onClick?.invoke()
                                },
                            )
                        }
                    }
                }
            }
        }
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
            .background(colorScheme.surface),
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
                    topPaddingProvider = { paddingValues.calculateTopPadding() },
                    scrollBehavior = scrollBehavior,
                    backdrop = backdrop,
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
    topPaddingProvider: () -> Dp = { 0.dp },
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onToast: (ToastData) -> Unit = {},
) {
    val strings = LocalStrings.current
    val colorScheme = MiuixTheme.colorScheme
    val density = LocalDensity.current
    var selectedTabIndex by rememberSaveable(userId, initialTab) { mutableIntStateOf(initialTab) }
    val tabs = remember(strings) { listOf(strings.userWorkTab, strings.userBookmarkTab) }
    val collapseState = remember(userId, pageState) {
        UserDetailHeaderCollapseState(initialOffsetPx = pageState.headerCollapseOffsetPx)
    }
    val headerCollapseConnection = remember(collapseState) { collapseState.asNestedScrollConnection() }
    var suppressCollapsedHeaderInTopBar by remember { mutableStateOf(false) }

    // 保留状态里的滚动位置用作初值：重建组合后网格回到离开时的位置，与出栈收回动画的落点一致。
    val worksGridState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = pageState.worksScroll.index,
        initialFirstVisibleItemScrollOffset = pageState.worksScroll.offset,
    )
    val bookmarksGridState = rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = pageState.bookmarksScroll.index,
        initialFirstVisibleItemScrollOffset = pageState.bookmarksScroll.offset,
    )

    // 组合销毁（栈换层）时回写滚动位置与头部折叠偏移；重建时由上面的初值播种。
    DisposableEffect(worksGridState, bookmarksGridState, collapseState, pageState) {
        onDispose {
            pageState.worksScroll = GridScrollPosition(
                index = worksGridState.firstVisibleItemIndex,
                offset = worksGridState.firstVisibleItemScrollOffset,
            )
            pageState.bookmarksScroll = GridScrollPosition(
                index = bookmarksGridState.firstVisibleItemIndex,
                offset = bookmarksGridState.firstVisibleItemScrollOffset,
            )
            pageState.headerCollapseOffsetPx = collapseState.offsetPx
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

    val fadeThresholdPx = with(density) { 48.dp.toPx() }
    LaunchedEffect(
        selectedTabIndex,
        isCurrentListAtTop,
        collapseState.isFullyExpanded,
        suppressCollapsedHeaderInTopBar,
        scrollBehavior.state.heightOffsetLimit,
    ) {
        if (isCurrentListAtTop && collapseState.isFullyExpanded) {
            scrollBehavior.state.heightOffset = 0f
        } else if (!isCurrentListAtTop &&
            scrollBehavior.state.heightOffsetLimit < 0f &&
            scrollBehavior.state.heightOffset == 0f
        ) {
            scrollBehavior.state.heightOffset = scrollBehavior.state.heightOffsetLimit
        }
        scrollBehavior.state.contentOffset = resolveUserDetailContentOffset(
            currentContentOffset = scrollBehavior.state.contentOffset,
            collapseOffsetPx = collapseState.offsetPx,
            visibleHeaderHeightPx = collapseState.visibleHeaderHeightPx,
            isFullyExpanded = collapseState.isFullyExpanded,
            isCurrentListAtTop = isCurrentListAtTop,
            suppressCollapsedHeaderInTopBar = suppressCollapsedHeaderInTopBar,
            fadeThresholdPx = fadeThresholdPx,
        )
    }

    // 共享资料区与「作品 / 收藏」主 TabRow 唯一挂载在两个 Tab 外部：
    // 资料区可滑入顶栏模糊区，吸顶后瀑布流画作继续穿过主 TabRow 与顶栏，顶部渐变模糊延伸至主 TabRow 下沿。
    UserDetailCollapsibleLayout(
        topPaddingProvider = topPaddingProvider,
        collapseState = collapseState,
        activeTabKey = selectedTabIndex,
        headerExtraNestedScroll = scrollBehavior.nestedScrollConnection,
        activeGridTopScrollPxProvider = {
            resolveGridTopScrollPx(if (selectedTabIndex == 0) worksGridState else bookmarksGridState)
        },
        backdropSourceModifier = Modifier
            .background(colorScheme.surface)
            .blurBackdropSource(backdrop),
        onSuppressionChanged = { suppressCollapsedHeaderInTopBar = it },
        topBlurOverlay = { topPaddingPxProvider, visibleHeaderPxProvider, mainTabHeightPxProvider ->
            val blurOverlayModifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val blurHeightPx = resolveBlurredBarHeightPx(
                        topPaddingPx = topPaddingPxProvider(),
                        visibleHeaderHeightPx = visibleHeaderPxProvider(),
                        mainTabHeightPx = mainTabHeightPxProvider(),
                    )
                    val placeable = measurable.measure(
                        constraints.copy(
                            minWidth = constraints.maxWidth,
                            minHeight = blurHeightPx,
                            maxHeight = blurHeightPx,
                        ),
                    )
                    layout(placeable.width, blurHeightPx) {
                        placeable.placeRelative(0, 0)
                    }
                }
            if (backdrop != null) {
                BlurredBar(
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    modifier = blurOverlayModifier,
                ) {}
            } else {
                Box(
                    modifier = blurOverlayModifier
                        .background(colorScheme.surface)
                        .transitionTopBarOccluder(),
                )
            }
        },
        profileHeader = {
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
        },
        mainTabRow = {
            MiuixGlassTabRow(
                tabs = tabs,
                selectedTabIndex = selectedTabIndex,
                onTabSelected = { selectedTabIndex = it },
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        },
    ) { contentTopPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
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
                        gridState = worksGridState,
                        onIllustClick = onIllustClick,
                        repository = repository,
                        banRepository = banRepository,
                        settingsRepository = settingsRepository,
                        contentTopPadding = contentTopPadding,
                        headerNestedScroll = headerCollapseConnection,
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
                        gridState = bookmarksGridState,
                        onIllustClick = onIllustClick,
                        repository = repository,
                        banRepository = banRepository,
                        settingsRepository = settingsRepository,
                        contentTopPadding = contentTopPadding,
                        headerNestedScroll = headerCollapseConnection,
                        scrollBehavior = scrollBehavior,
                        isRefreshing = isRefreshing && isBookmarksActive,
                        onRefresh = onRefresh,
                    )
                }
            }
        }
    }
}
