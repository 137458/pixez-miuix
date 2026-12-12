package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.UserDetail
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.repository.filterIllustsBySettings
import com.perol.pixez.shared.data.repository.UserRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.IllustClipboard
import com.perol.pixez.shared.platform.IllustShare
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.buildUserCopyInfo
import com.perol.pixez.shared.ui.components.HtmlCaptionText
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.runClipboardShare
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.UserDetailCollapsibleLayout
import com.perol.pixez.shared.ui.components.resolveGridTopScrollPx
import com.perol.pixez.shared.ui.coui.component.CouiIllustGrid
import com.perol.pixez.shared.ui.coui.component.CouiSegmentVariant
import com.perol.pixez.shared.ui.coui.component.CouiSegmentedTabs
import com.perol.pixez.shared.ui.coui.component.resolveCouiSegmentVariant
import com.perol.pixez.shared.ui.coui.component.couiPressFeedback
import com.perol.pixez.shared.ui.coui.core.CouiErrorPlaceholder
import com.perol.pixez.shared.ui.coui.core.CouiPlaceholder
import com.perol.pixez.shared.ui.coui.core.CouiSecondaryScaffold
import com.perol.pixez.shared.ui.coui.core.CouiTopBarIconButton
import com.perol.pixez.shared.ui.coui.icon.CouiIcons
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalBookmarkRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.LocalUserRepository
import com.perol.pixez.shared.ui.state.GridScrollPosition
import com.perol.pixez.shared.ui.state.IllustPagedListState
import com.perol.pixez.shared.ui.state.IllustPagedPage
import com.perol.pixez.shared.ui.state.UserDetailHeaderCollapseState
import com.perol.pixez.shared.ui.state.UserDetailPageState
import com.perol.pixez.shared.ui.state.sanitizeBookmarkRestrictIndex
import com.perol.pixez.shared.ui.state.visibleBookmarkRestrictCount
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch

/**
 * COUI 用户详情页（画师详情）：折叠大标题顶栏 + 资料区 +「作品 / 收藏」瀑布流。
 *
 * 业务编排与 MIUIX 版一致：资料加载/失败回退、关注切换、作品与公开/私密收藏分页、
 * 滚动位置与分页状态经 [UserDetailPageState] 跨组合保留、更多菜单（相关画师/小说/
 * 复制/分享）。容器与底色由 [CouiSecondaryScaffold] 唯一提供，资料区与 Tab 头随滚动
 * 进顶栏覆盖区；刷新与更多入口收敛到顶栏 actions 槽，列表仍不做下拉刷新。
 */
@Composable
internal fun CouiUserDetailScreen(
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
    val repository = LocalUserRepository.current
    val bookmarkRepository = LocalBookmarkRepository.current
    val banRepository = LocalBanRepository.current
    val settingsRepository = LocalSettingsRepository.current
    val accountRepository = LocalAccountRepository.current
    val toastSink = LocalToastSink.current
    val strings = LocalStrings.current
    val coroutineScope = rememberCoroutineScope()

    // 重试计数：顶栏刷新与错误占位重试都经此触发资料重新加载。
    var retryCount by rememberSaveable(userId) { mutableIntStateOf(0) }

    val currentAccountState = produceState<AccountPersist?>(initialValue = null, accountRepository) {
        value = suspendRunCatchingNonCancel { accountRepository.currentAccount() }
            .onFailure { Napier.w(tag = "CurrentAccount", throwable = it) { "加载当前账号失败(CouiUserDetailScreen)" } }
            .getOrNull()
        accountRepository.loginEventFlow.collect {
            value = suspendRunCatchingNonCancel { accountRepository.currentAccount() }
                .onFailure { Napier.w(tag = "CurrentAccount", throwable = it) { "登录事件后加载当前账号失败(CouiUserDetailScreen)" } }
                .getOrNull()
        }
    }
    val isCurrentUser = remember(currentAccountState.value, userId) {
        val currentId = currentAccountState.value?.userId?.toLongOrNull()
        currentId != null && currentId == userId
    }

    // 初值取保留状态里的最近资料：栈换层重建组合后首帧即渲染内容，避免出栈动画落点空白。
    val detailState = produceState<Result<UserDetail>?>(
        initialValue = pageState.userDetail?.let { Result.success(it) },
        userId,
        repository,
        retryCount,
    ) {
        val loaded = suspendRunCatchingNonCancel { repository.getUserDetail(userId) }
        val cached = pageState.userDetail
        if (loaded.isSuccess) {
            pageState.userDetail = loaded.getOrNull()
            value = loaded
        } else {
            value = cached?.let { Result.success(it) } ?: loaded
        }
    }

    val result = detailState.value
    val userDetail = result?.getOrNull()
    var isFollowed by rememberSaveable(userDetail) {
        mutableStateOf(userDetail?.user?.isFollowed ?: false)
    }
    // 进行中标志用 remember：进程恢复后协程不会恢复，避免关注按钮被永久禁用。
    var isFollowLoading by remember { mutableStateOf(false) }

    val onFollowToggle: (UserDetail) -> Unit = { detail ->
        if (!isFollowLoading) {
            coroutineScope.launch {
                try {
                    isFollowLoading = true
                    suspendRunCatchingNonCancel {
                        if (isFollowed) {
                            bookmarkRepository.unfollowUser(detail.user.id)
                        } else {
                            bookmarkRepository.followUser(detail.user.id)
                        }
                    }.onSuccess {
                        isFollowed = !isFollowed
                    }.onFailure { e ->
                        toastSink(
                            ToastData(
                                "${strings.follow}: ${PixivApiErrorFormatter.format(e, strings)}",
                                ToastType.Error,
                            )
                        )
                    }
                } finally {
                    isFollowLoading = false
                }
            }
        }
    }

    CouiSecondaryScaffold(
        title = userDetail?.user?.name.orEmpty(),
        onBack = onBack,
        actions = {
            CouiUserDetailActions(
                detail = userDetail,
                strings = strings,
                onRefresh = { retryCount++ },
                onRelatedUsersClick = onRelatedUsersClick,
                onUserNovelsClick = onUserNovelsClick,
                onToast = { toastSink(it) },
            )
        },
    ) { padding ->
        when {
            result == null -> CouiPlaceholder(
                message = strings.loading,
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding),
            )

            userDetail != null -> CouiUserDetailTabs(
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
                padding = padding,
                onToast = toastSink,
            )

            else -> CouiErrorPlaceholder(
                error = result.exceptionOrNull(),
                onRetry = { retryCount++ },
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding),
            )
        }
    }
}

/**
 * COUI 用户页顶栏动作：刷新 + 更多菜单，由宿主塞进 [CouiSecondaryScaffold] 的 actions 槽。
 *
 * [CouiTopBarIconButton] 只在顶栏槽内可用（材质与图标色由顶栏下发）；菜单锚点与展开态与按钮同层，
 * 顶栏折叠时锚点跟着槽位走。
 */
@Composable
private fun CouiUserDetailActions(
    detail: UserDetail?,
    strings: AppStrings,
    onRefresh: () -> Unit,
    onRelatedUsersClick: ((Long) -> Unit)?,
    onUserNovelsClick: ((Long, String) -> Unit)?,
    onToast: (ToastData) -> Unit,
) {
    val menuAnchor = rememberCouiMenuAnchor()
    var menuExpanded by rememberSaveable { mutableStateOf(false) }

    CouiTopBarIconButton(
        onClick = onRefresh,
        icon = CouiIcons.Refresh,
        contentDescription = strings.refresh,
    )
    if (detail != null) {
        Box(modifier = Modifier.couiMenuAnchor(menuAnchor)) {
            CouiTopBarIconButton(
                onClick = { menuAnchor.open { menuExpanded = true } },
                icon = CouiIcons.More,
                contentDescription = strings.menuMoreActions,
            )
            CouiUserMoreMenu(
                detail = detail,
                expanded = menuExpanded,
                anchor = menuAnchor,
                strings = strings,
                onRelatedUsersClick = onRelatedUsersClick,
                onUserNovelsClick = onUserNovelsClick,
                onDismiss = { menuExpanded = false },
                onToast = onToast,
            )
        }
    }
}

/** COUI 更多菜单：与 MIUIX 版同一批动作（相关画师/小说、复制信息/链接、分享链接）。 */
@Composable
private fun CouiUserMoreMenu(
    detail: UserDetail,
    expanded: Boolean,
    anchor: CouiMenuAnchor,
    strings: AppStrings,
    onRelatedUsersClick: ((Long) -> Unit)?,
    onUserNovelsClick: ((Long, String) -> Unit)?,
    onDismiss: () -> Unit,
    onToast: (ToastData) -> Unit,
) {
    val clipboard = remember { IllustClipboard() }
    val share = remember { IllustShare() }
    val userUrl = remember(detail.user.id) { AppConstants.Urls.pixivUserUrl(detail.user.id) }

    val items = buildList {
        if (onRelatedUsersClick != null) {
            add(CouiMenuItem(value = "related_users", text = strings.relatedUsers))
        }
        if (onUserNovelsClick != null) {
            add(CouiMenuItem(value = "user_novels", text = strings.userNovels))
        }
        add(CouiMenuItem(value = "copy_info", text = strings.menuCopyInfo, dividerBefore = true))
        add(CouiMenuItem(value = "copy_link", text = strings.menuCopyLink))
        add(CouiMenuItem(value = "share", text = strings.menuShareLink))
    }

    Menu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        anchor = anchor,
        headerText = strings.menuMoreActions,
        items = items,
        onItemClick = { item ->
            onDismiss()
            when (item.value) {
                "related_users" -> onRelatedUsersClick?.invoke(detail.user.id)
                "user_novels" -> onUserNovelsClick?.invoke(detail.user.id, detail.user.name)
                "copy_info" -> runClipboardShare(
                    success = ToastData(strings.copiedToClipboard, ToastType.Success),
                    failurePrefix = "${strings.copy}${strings.failedSuffix}",
                    onToast = onToast,
                ) { clipboard.copy(buildUserCopyInfo(detail)) }
                "copy_link" -> runClipboardShare(
                    success = ToastData(strings.copiedToClipboard, ToastType.Success),
                    failurePrefix = "${strings.copy}${strings.failedSuffix}",
                    onToast = onToast,
                ) { clipboard.copy(userUrl) }
                "share" -> runClipboardShare(
                    success = ToastData(strings.share, ToastType.Success),
                    failurePrefix = "${strings.share}${strings.failedSuffix}",
                    onToast = onToast,
                ) { share.share(userUrl, detail.user.name) }
            }
        },
    )
}

/**
 * 页签正文是否允许发起数据加载。
 *
 * 两个 Tab 的正文始终保持组合（切换时不销毁列表、重建后不重复请求），
 * 但未访问过的 Tab 不应提前发请求，因此加载单独门控。
 */
internal fun shouldLoadCouiTabContent(active: Boolean, loadedOnce: Boolean): Boolean = active || loadedOnce

/**
 * 「作品 / 收藏」双 Tab 容器：顶部共享唯一资料区与「作品 / 收藏」主 TabRow，
 * 上滑时资料区折叠让主 TabRow 吸顶；下方两个网格均保持组合避免切换销毁列表。
 */
@Composable
private fun CouiUserDetailTabs(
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
    initialTab: Int,
    padding: PaddingValues,
    onToast: (ToastData) -> Unit,
) {
    val strings = LocalStrings.current
    val tabLabels = remember(strings) {
        listOf(strings.userWorkTab, strings.userBookmarkTab)
    }
    var selectedTabIndex by rememberSaveable(userId, initialTab) { mutableIntStateOf(initialTab) }
    // 两行均在资料区下方正文内，统一采用不透明常规档分段控件，避免视觉风格与尺寸割裂。
    val segmentVariant = resolveCouiSegmentVariant(
        small = false,
        sharedBackdropAvailable = false,
        anyRowInsideBackdropContent = true,
    )
    val collapseState = remember(userId, pageState) {
        UserDetailHeaderCollapseState(initialOffsetPx = pageState.headerCollapseOffsetPx)
    }
    val headerCollapseConnection = remember(collapseState) { collapseState.asNestedScrollConnection() }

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

    UserDetailCollapsibleLayout(
        topPaddingProvider = { padding.calculateTopPadding() },
        collapseState = collapseState,
        activeTabKey = selectedTabIndex,
        activeGridTopScrollPxProvider = {
            resolveGridTopScrollPx(if (selectedTabIndex == 0) worksGridState else bookmarksGridState)
        },
        profileHeader = {
            CouiUserProfileHeader(
                userDetail = userDetail,
                isCurrentUser = isCurrentUser,
                isFollowed = isFollowed,
                isFollowLoading = isFollowLoading,
                onFollowClick = onFollowClick,
                onFollowListClick = onFollowListClick,
                onFollowerListClick = onFollowerListClick,
                onIllustClick = onIllustClick,
                onToast = onToast,
            )
        },
        mainTabRow = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 6.dp),
            ) {
                CouiSegmentedTabs(
                    items = tabLabels,
                    selectedIndex = selectedTabIndex,
                    onSelect = { selectedTabIndex = it },
                    variant = segmentVariant,
                )
            }
        },
    ) { contentTopPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val isWorksActive = selectedTabIndex == 0
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isWorksActive) 1f else 0f
                        translationX = if (isWorksActive) 0f else 100000f
                    }
                    .then(if (!isWorksActive) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                CouiUserWorksTab(
                    userId = userId,
                    pageState = pageState,
                    gridState = worksGridState,
                    onIllustClick = onIllustClick,
                    repository = repository,
                    banRepository = banRepository,
                    settingsRepository = settingsRepository,
                    padding = padding,
                    contentTopPadding = contentTopPadding,
                    headerNestedScroll = headerCollapseConnection,
                    emptyText = strings.userNoWorks,
                    loadEnabled = shouldLoadCouiTabContent(active = isWorksActive, loadedOnce = worksLoadedOnce),
                )
            }

            val isBookmarksActive = selectedTabIndex == 1
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isBookmarksActive) 1f else 0f
                        translationX = if (isBookmarksActive) 0f else 100000f
                    }
                    .then(if (!isBookmarksActive) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                CouiUserBookmarksTab(
                    userId = userId,
                    pageState = pageState,
                    isCurrentUser = isCurrentUser,
                    gridState = bookmarksGridState,
                    onIllustClick = onIllustClick,
                    repository = repository,
                    banRepository = banRepository,
                    settingsRepository = settingsRepository,
                    padding = padding,
                    contentTopPadding = contentTopPadding,
                    headerNestedScroll = headerCollapseConnection,
                    variant = segmentVariant,
                    loadEnabled = shouldLoadCouiTabContent(active = isBookmarksActive, loadedOnce = bookmarksLoadedOnce),
                )
            }
        }
    }
}

/** 资料区：头像/账号、关注按钮、关注数/粉丝数/外链、签名。 */
@Composable
private fun CouiUserProfileHeader(
    userDetail: UserDetail,
    isCurrentUser: Boolean,
    isFollowed: Boolean,
    isFollowLoading: Boolean,
    onFollowClick: () -> Unit,
    onFollowListClick: () -> Unit,
    onFollowerListClick: () -> Unit,
    onIllustClick: (Long) -> Unit,
    onToast: (ToastData) -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme

    // 外部链接统一经 scheme 白名单打开，失败提示由宿主 Toast 承载。
    val openExternalUrl: (String) -> Unit = { url ->
        openSafeUrl(url, strings, onError = { message -> onToast(ToastData(message, ToastType.Error)) })
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PixivAsyncImage(
                model = userDetail.user.profileImageUrls.medium,
                contentDescription = userDetail.user.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = userDetail.user.name,
                    kind = CouiTextKind.ItemTitle,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "@${userDetail.user.account}",
                    kind = CouiTextKind.ItemSummary,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isCurrentUser) {
                CouiFollowButton(
                    isFollowed = isFollowed,
                    enabled = !isFollowLoading,
                    strings = strings,
                    onClick = onFollowClick,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val followCount = userDetail.profile.totalFollowUsers
            CouiProfileLinkText(
                text = strings.userFollowCount.format(followCount),
                enabled = followCount > 0,
                color = scheme.onSurface,
                onClick = onFollowListClick,
            )
            val followerCount = userDetail.profile.totalMypixivUsers
            CouiProfileLinkText(
                text = strings.userFollowerCount.format(followerCount),
                enabled = followerCount > 0,
                color = scheme.onSurface,
                onClick = onFollowerListClick,
            )
            userDetail.profile.twitterUrl?.takeIf { it.isNotBlank() }?.let { url ->
                CouiProfileLinkText(text = "Twitter", color = scheme.accentOnSurface) { openExternalUrl(url) }
            }
            userDetail.profile.pawooUrl?.takeIf { it.isNotBlank() }?.let { url ->
                CouiProfileLinkText(text = "Pawoo", color = scheme.accentOnSurface) { openExternalUrl(url) }
            }
            userDetail.profile.webpage?.takeIf { it.isNotBlank() }?.let { url ->
                CouiProfileLinkText(text = strings.userWebpage, color = scheme.accentOnSurface) { openExternalUrl(url) }
            }
        }

        userDetail.user.comment?.takeIf { it.isNotBlank() }?.let { bio ->
            HtmlCaptionText(
                html = bio,
                onIllustClick = onIllustClick,
                onLinkClick = openExternalUrl,
                style = LocalCouiTextStyle.current,
                color = scheme.onSurfaceVariant,
                linkColor = scheme.accent,
                toggleStyle = LocalCouiTextStyle.current,
                collapsible = true,
                collapsedMaxLines = 2,
            )
        }
    }
}

/** 关注按钮：未关注为强调胶囊，已关注为容器底色胶囊。 */
@Composable
private fun CouiFollowButton(
    isFollowed: Boolean,
    enabled: Boolean,
    strings: AppStrings,
    onClick: () -> Unit,
) {
    val scheme = CouiTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (isFollowed) scheme.container else scheme.accent)
            .couiPressFeedback(interactionSource, enabled = enabled, list = false)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isFollowed) strings.followed else strings.follow,
            kind = CouiTextKind.ItemSummary,
            color = if (isFollowed) scheme.onSurface else scheme.onAccent,
            maxLines = 1,
        )
    }
}

/** 资料区可点文本（关注数/粉丝数/外链）：无底色，按下走库的按压蒙层。 */
@Composable
private fun CouiProfileLinkText(
    text: String,
    color: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Text(
        text = text,
        kind = CouiTextKind.ItemSummary,
        color = if (enabled) color else color.copy(alpha = 0.5f),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .couiPressFeedback(interactionSource, enabled = enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(vertical = 2.dp),
    )
}

/** 作品 Tab：加载用户作品并展示，分页状态经 [UserDetailPageState] 保留。 */
@Composable
private fun CouiUserWorksTab(
    userId: Long,
    pageState: UserDetailPageState,
    gridState: LazyStaggeredGridState,
    onIllustClick: (Long) -> Unit,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    padding: PaddingValues,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    emptyText: String,
    loadEnabled: Boolean,
) {
    var retryCount by rememberSaveable(userId) { mutableIntStateOf(0) }

    val listState = remember(userId, pageState) {
        pageState.works ?: IllustPagedListState(
            fetch = { nextUrl ->
                val response = repository.getUserIllustsResponse(userId, nextUrl = nextUrl)
                IllustPagedPage(response.illusts, response.nextUrl)
            },
            filter = { rawIllusts -> banRepository.filterIllustsBySettings(rawIllusts, settingsRepository) },
            filterVersionProvider = { settingsRepository.filterChangeVersion.value },
        ).also { pageState.works = it }
    }
    val coroutineScope = rememberCoroutineScope()

    val filterChangeVersion = settingsRepository.filterChangeVersion.collectAsState().value
    LaunchedEffect(userId, retryCount, filterChangeVersion, loadEnabled) {
        if (!loadEnabled) return@LaunchedEffect
        if (listState.refilterIfChanged()) return@LaunchedEffect
        listState.loadFirst(force = retryCount > 0)
    }

    val loadMore: () -> Unit = {
        coroutineScope.launch { listState.loadMore() }
    }

    CouiUserTabBody(
        illusts = listState.filteredIllusts,
        initialError = listState.initialError,
        hasMore = listState.nextUrl != null,
        isLoadingMore = listState.isLoadingMore,
        loadMoreError = listState.loadMoreError,
        isRefreshing = listState.isRefreshing,
        header = null,
        gridState = gridState,
        onLoadMore = loadMore,
        onIllustClick = onIllustClick,
        padding = padding,
        contentTopPadding = contentTopPadding,
        headerNestedScroll = headerNestedScroll,
        onRetry = { retryCount++ },
        emptyText = emptyText,
    )
}

/** 收藏 Tab：公开/私密切换，两套分页状态各自保留。 */
@Composable
private fun CouiUserBookmarksTab(
    userId: Long,
    pageState: UserDetailPageState,
    isCurrentUser: Boolean,
    gridState: LazyStaggeredGridState,
    onIllustClick: (Long) -> Unit,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    padding: PaddingValues,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    variant: CouiSegmentVariant,
    loadEnabled: Boolean,
) {
    val strings = LocalStrings.current
    // 收藏可见性：0 = 公开(public)，1 = 私密(private)。
    // 私密收藏只对本人账号存在，他人主页隐藏入口并强制收敛到公开。
    var selectedRestrictIndex by rememberSaveable(userId) { mutableIntStateOf(0) }
    val effectiveRestrictIndex = sanitizeBookmarkRestrictIndex(isCurrentUser, selectedRestrictIndex)
    LaunchedEffect(isCurrentUser) {
        val sanitized = sanitizeBookmarkRestrictIndex(isCurrentUser, selectedRestrictIndex)
        if (sanitized != selectedRestrictIndex) selectedRestrictIndex = sanitized
    }
    val coroutineScope = rememberCoroutineScope()

    var publicRetryCount by rememberSaveable(userId) { mutableIntStateOf(0) }
    val publicState = remember(userId, pageState) {
        pageState.publicBookmarks ?: IllustPagedListState(
            fetch = { nextUrl ->
                val response = repository.getUserBookmarksResponse(userId, "public", nextUrl = nextUrl)
                IllustPagedPage(response.illusts, response.nextUrl)
            },
            filter = { rawIllusts -> banRepository.filterIllustsBySettings(rawIllusts, settingsRepository) },
            filterVersionProvider = { settingsRepository.filterChangeVersion.value },
        ).also { pageState.publicBookmarks = it }
    }
    var privateRetryCount by rememberSaveable(userId) { mutableIntStateOf(0) }
    val privateState = remember(userId, pageState) {
        pageState.privateBookmarks ?: IllustPagedListState(
            fetch = { nextUrl ->
                val response = repository.getUserBookmarksResponse(userId, "private", nextUrl = nextUrl)
                IllustPagedPage(response.illusts, response.nextUrl)
            },
            filter = { rawIllusts -> banRepository.filterIllustsBySettings(rawIllusts, settingsRepository) },
            filterVersionProvider = { settingsRepository.filterChangeVersion.value },
        ).also { pageState.privateBookmarks = it }
    }

    val filterChangeVersion = settingsRepository.filterChangeVersion.collectAsState().value
    LaunchedEffect(effectiveRestrictIndex, publicRetryCount, privateRetryCount, filterChangeVersion, loadEnabled) {
        if (!loadEnabled) return@LaunchedEffect
        val isPublic = effectiveRestrictIndex == 0
        val activeState = if (isPublic) publicState else privateState
        val activeRetryCount = if (isPublic) publicRetryCount else privateRetryCount
        if (activeState.refilterIfChanged()) return@LaunchedEffect
        activeState.loadFirst(force = activeRetryCount > 0)
    }

    val loadMore: () -> Unit = {
        val activeState = if (effectiveRestrictIndex == 0) publicState else privateState
        coroutineScope.launch { activeState.loadMore() }
    }

    val restrictLabels = remember(strings, isCurrentUser) {
        listOf(strings.userPublicRestrict, strings.userPrivateRestrict)
            .take(visibleBookmarkRestrictCount(isCurrentUser))
    }
    // 他人主页只有公开收藏一个入口时不再渲染单项分段控件。
    val bookmarkHeader: (@Composable () -> Unit)? = if (restrictLabels.size > 1) {
        {
            // 网格外层 contentPadding 已留左右 10.dp，此处补 6.dp 使总边距与主 TabRow（16.dp）对齐。
            Box(modifier = Modifier.padding(start = 6.dp, top = 4.dp, end = 6.dp, bottom = 2.dp)) {
                CouiSegmentedTabs(
                    items = restrictLabels,
                    selectedIndex = effectiveRestrictIndex,
                    onSelect = {
                        selectedRestrictIndex = sanitizeBookmarkRestrictIndex(isCurrentUser, it)
                    },
                    variant = variant,
                )
            }
        }
    } else {
        null
    }

    val isPublic = effectiveRestrictIndex == 0
    val activeState = if (isPublic) publicState else privateState

    CouiUserTabBody(
        illusts = activeState.filteredIllusts,
        initialError = activeState.initialError,
        hasMore = activeState.nextUrl != null,
        isLoadingMore = activeState.isLoadingMore,
        loadMoreError = activeState.loadMoreError,
        isRefreshing = activeState.isRefreshing,
        header = bookmarkHeader,
        gridState = gridState,
        onLoadMore = loadMore,
        onIllustClick = onIllustClick,
        padding = padding,
        contentTopPadding = contentTopPadding,
        headerNestedScroll = headerNestedScroll,
        onRetry = { if (isPublic) publicRetryCount++ else privateRetryCount++ },
        emptyText = if (isPublic) {
            strings.userNoBookmarks.format(strings.userPublicRestrict)
        } else {
            strings.userNoBookmarks.format(strings.userPrivateRestrict)
        },
    )
}

/**
 * Tab 内容容器：通过 [CouiIllustGrid] 的 `stateContent` 在同一网格实例内部渲染加载 / 空态 / 错误 / 列表，
 * 保持 `header` 内的「公开 / 私密」分段控件存活，避免首次切换丢动画。
 */
@Composable
private fun CouiUserTabBody(
    illusts: List<Illust>?,
    initialError: Throwable?,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: Throwable?,
    isRefreshing: Boolean,
    header: (@Composable () -> Unit)?,
    gridState: LazyStaggeredGridState,
    onLoadMore: () -> Unit,
    onIllustClick: (Long) -> Unit,
    padding: PaddingValues,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    onRetry: () -> Unit,
    emptyText: String,
) {
    val strings = LocalStrings.current
    val hasHeader = header != null
    // 顶部留白读取来自宿主的活 PaddingValues（含顶栏 + 可见资料区 + 主 TabRow），
    // 资料区收起且主 TabRow 吸顶后画作可滚入顶栏覆盖区触发 COUI 顶栏渐变模糊。
    val contentPadding = remember(padding, contentTopPadding, hasHeader) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 10.dp
            override fun calculateTopPadding() =
                contentTopPadding.calculateTopPadding() + if (hasHeader) 2.dp else 8.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 10.dp
            override fun calculateBottomPadding() = padding.calculateBottomPadding() + 8.dp
        }
    }

    val stateContent: (@Composable () -> Unit)? = when {
        illusts == null && initialError == null -> {
            { CouiPlaceholder(message = strings.loading, modifier = Modifier.fillMaxSize()) }
        }
        illusts != null && illusts.isEmpty() && !isLoadingMore -> {
            { CouiPlaceholder(message = emptyText, modifier = Modifier.fillMaxSize()) }
        }
        illusts == null -> {
            {
                CouiErrorPlaceholder(
                    error = initialError,
                    onRetry = onRetry,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        else -> null
    }
    val isListContent = stateContent == null

    CouiIllustGrid(
        illusts = if (isListContent) illusts.orEmpty() else emptyList(),
        state = gridState,
        onIllustClick = onIllustClick,
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(padding)
            .nestedScroll(headerNestedScroll),
        contentPadding = contentPadding,
        header = header,
        stateContent = stateContent,
        hasMore = if (isListContent) hasMore else false,
        isLoadingMore = if (isListContent) isLoadingMore else false,
        loadMoreError = if (isListContent) loadMoreError else null,
        isRefreshing = isRefreshing,
        onLoadMore = if (isListContent) onLoadMore else null,
    )
}
