package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.containerTransitionBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.isLoggedIn
import com.perol.pixez.shared.ui.state.IllustFeedRestoreCache
import com.perol.pixez.shared.ui.state.rememberHelloFeedState
import com.perol.pixez.shared.ui.components.EmptyPlaceholder
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.IllustStaggeredGrid
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalBottomBarContentPadding
import com.perol.pixez.shared.ui.i18n.LocalStrings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource

/**
 * 首页/推荐页：顶部标题栏 + 真实推荐插画瀑布流。
 */
@Composable
fun HelloScreen(
    onIllustClick: (Long) -> Unit,
    onUserClick: (Long) -> Unit = {},
    onSettingsClick: () -> Unit,
    onLoginClick: () -> Unit,
    onRecomUserClick: () -> Unit,
    onNovelBrowseClick: () -> Unit = {},
    feedRestore: IllustFeedRestoreCache,
    reselectFlow: kotlinx.coroutines.flow.Flow<Unit>? = null,
) {
    val strings = LocalStrings.current
    val bottomBarPadding = LocalBottomBarContentPadding.current
    // 推荐页业务状态由皮肤无关的 HelloFeedState 提供，MIUIX/COUI 只替换 UI 壳。
    val feed = rememberHelloFeedState(feedRestore, reselectFlow, onLoginClick)
    val listState = feed.listState
    val gridState = feed.gridState
    val isManualRefreshing = feed.isManualRefreshing
    val user = feed.user
    val isLoggedIn = feed.isLoggedIn
    val showLoginDialog = feed.showLoginDialog
    val triggerManualRefresh: () -> Unit = feed.refresh

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.tabRecommend,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        actions = {
            GlassIconButton(
                onClick = triggerManualRefresh,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = strings.refresh,
                )
            }
            if (isLoggedIn == false) {
                GlassIconButton(
                    onClick = onLoginClick,
                    modifier = Modifier.containerTransitionBounds(
                        config = Config.Login,
                        cornerRadius = 20.dp,
                        respectSafeViewport = false,
                    ),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Contacts),
                        contentDescription = strings.goLogin,
                    )
                }
            }
            if (isLoggedIn == true) {
                GlassIconButton(
                    onClick = onRecomUserClick,
                    modifier = Modifier.containerTransitionBounds(
                        config = Config.RecomUserList,
                        cornerRadius = 20.dp,
                        respectSafeViewport = false,
                    ),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.AddCircle),
                        contentDescription = strings.recomUserTitle,
                    )
                }
                val currentUser = user
                val targetUserId = currentUser?.userId?.toLongOrNull()
                if (currentUser != null && targetUserId != null) {
                    GlassIconButton(
                        onClick = { onUserClick(targetUserId) },
                        modifier = Modifier.containerTransitionBounds(
                            config = Config.UserDetail(targetUserId),
                            cornerRadius = 20.dp,
                            respectSafeViewport = false,
                        ),
                    ) {
                        PixivAsyncImage(
                            model = currentUser.userImage,
                            contentDescription = strings.myProfile,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape),
                        )
                    }
                }
            }
            GlassIconButton(
                onClick = onNovelBrowseClick,
                modifier = Modifier.containerTransitionBounds(
                    config = Config.Novel,
                    cornerRadius = 20.dp,
                    respectSafeViewport = false,
                ),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Notes),
                    contentDescription = strings.novelBrowseTitle,
                )
            }
            GlassIconButton(
                onClick = onSettingsClick,
                modifier = Modifier.containerTransitionBounds(
                    config = Config.Settings,
                    cornerRadius = 20.dp,
                    respectSafeViewport = false,
                ),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                    contentDescription = strings.tabSettings,
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
        ) {
            val currentIllusts = listState.filteredIllusts
            when {
                currentIllusts == null && listState.initialError == null -> LoadingPlaceholder(modifier = Modifier.fillMaxSize().padding(paddingValues))
                currentIllusts == null && listState.initialError != null -> ErrorPlaceholder(
                    error = listState.initialError,
                    onRetry = { triggerManualRefresh() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                )
                currentIllusts != null -> {
                    if (currentIllusts.isEmpty()) {
                        EmptyPlaceholder(
                            message = strings.noData,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues),
                        )
                    } else {
                        PullToRefresh(
                            isRefreshing = isManualRefreshing,
                            onRefresh = triggerManualRefresh,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = paddingValues.calculateTopPadding()),
                            topAppBarScrollBehavior = scrollBehavior,
                        ) {
                            IllustStaggeredGrid(
                                topAppBarScrollBehavior = scrollBehavior,
                                illusts = currentIllusts,
                                state = gridState,
                                onIllustClick = onIllustClick,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                                contentPadding = PaddingValues(
                                    start = 8.dp,
                                    top = paddingValues.calculateTopPadding() + 8.dp,
                                    end = 8.dp,
                                    bottom = bottomBarPadding,
                                ),
                                hasMore = listState.nextUrl != null,
                                isLoadingMore = listState.isLoadingMore,
                                loadMoreError = listState.loadMoreError,
                                onLoadMore = feed.loadMore,
                            )
                        }
                    }
                }
            }

            // 未登录提示弹窗：放在 BlurTopBarScaffold 内层以便读取 LocalBackdrop，同时由
            // renderInRootScaffold = true 挂入根 Scaffold 槽位覆盖底栏。
            GlassDialog(
                show = showLoginDialog,
                onDismissRequest = { feed.dismissLoginDialog() },
                backdrop = LocalBackdrop.current,
                title = strings.dialogNeedLogin,
                summary = strings.dialogNeedLoginSummary,
            ) {
                GlassDialogDualButtons(
                    secondaryText = strings.btnCancelLogin,
                    onSecondaryClick = { feed.dismissLoginDialog() },
                    primaryText = strings.btnGoLogin,
                    onPrimaryClick = { feed.goLogin() },
                )
            }
        }
    }
}

