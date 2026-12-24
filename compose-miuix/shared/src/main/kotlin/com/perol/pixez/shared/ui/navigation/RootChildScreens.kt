package com.perol.pixez.shared.ui.navigation

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.perol.pixez.shared.ui.components.LocalMainLoginPromptedState
import com.perol.pixez.shared.ui.components.LocalMainTabPageActive
import com.perol.pixez.shared.ui.state.MainFeedRestore
import com.perol.pixez.shared.ui.skin.LocalSkinPages
import com.perol.pixez.shared.ui.skin.CouiUserListKind
import com.perol.pixez.shared.ui.screens.AboutScreen
import com.perol.pixez.shared.ui.screens.AccountEditScreen
import com.perol.pixez.shared.ui.screens.AccountManageScreen
import com.perol.pixez.shared.ui.screens.BoardScreen
import com.perol.pixez.shared.ui.screens.BookTagScreen
import com.perol.pixez.shared.ui.screens.CommentsScreen
import com.perol.pixez.shared.ui.screens.CopyTextSettingScreen
import com.perol.pixez.shared.ui.screens.DataExportScreen
import com.perol.pixez.shared.ui.screens.DownloadHistoryScreen
import com.perol.pixez.shared.ui.screens.DownloadSettingScreen
import com.perol.pixez.shared.ui.screens.DownloadTaskScreen
import com.perol.pixez.shared.ui.screens.GuideScreen
import com.perol.pixez.shared.ui.screens.HistoryScreen
import com.perol.pixez.shared.ui.screens.IllustDetailScreen
import com.perol.pixez.shared.ui.screens.IllustSeriesScreen
import com.perol.pixez.shared.ui.screens.InteractionSettingScreen
import com.perol.pixez.shared.ui.screens.LanguageSettingScreen
import com.perol.pixez.shared.ui.screens.LayoutSettingScreen
import com.perol.pixez.shared.ui.screens.LoginScreen
import com.perol.pixez.shared.ui.screens.NetworkSettingScreen
import com.perol.pixez.shared.ui.screens.NovelScreen
import com.perol.pixez.shared.ui.screens.NovelViewerScreen
import com.perol.pixez.shared.ui.screens.QualitySettingScreen
import com.perol.pixez.shared.ui.screens.RecomUserScreen
import com.perol.pixez.shared.ui.screens.RelatedIllustsScreen
import com.perol.pixez.shared.ui.screens.SearchScreen
import com.perol.pixez.shared.ui.screens.SettingsScreen
import com.perol.pixez.shared.ui.screens.ShieldScreen
import com.perol.pixez.shared.ui.screens.SpotlightDetailScreen
import com.perol.pixez.shared.ui.screens.ThanksScreen
import com.perol.pixez.shared.ui.screens.ThemeSettingScreen
import com.perol.pixez.shared.ui.screens.UpdateSettingScreen
import com.perol.pixez.shared.ui.screens.UserDetailScreen
import com.perol.pixez.shared.ui.screens.UserFollowListScreen
import com.perol.pixez.shared.ui.screens.UserFollowerListScreen
import com.perol.pixez.shared.ui.screens.UserNovelListScreen
import com.perol.pixez.shared.ui.screens.UserRelatedListScreen
import com.perol.pixez.shared.ui.screens.UserShowAISettingScreen
import com.perol.pixez.shared.ui.screens.WelcomePageSettingScreen
import com.perol.pixez.shared.ui.screens.MoreSettingsScreen
import com.perol.pixez.shared.ui.screens.WidgetRecommendSettingScreen
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage

/**
 * [RootContent] 中各导航子页面（[Config]）的渲染函数集合。
 *
 * 这些函数由原 `RootContent.kt` 中巨型 `when (child.instance)` 的各个分支原样抽取而来，
 * 每个函数负责将某一类子页面映射到对应的 Screen 调用。
 * 分发编排仍保留在 [RootContent] 内，此处仅承载「渲染哪一个页面」的具体实现。
 *
 * 中-9 注入单通道：render* 只传路由参数与导航回调，数据仓储一律由各 Screen 内部
 * 从 `LocalXxxRepository` 读取（RootContent 组合根统一 provide），不再逐层穿参。
 */

/**
 * 使用 HorizontalPager 管理并渲染 5 个一级主页面。
 *
 * 参考 localsend-miuix 实现：
 * 1. 5 个主页面在水平方向物理相邻排布，切换标签时通过 Pager 平滑滚动，
 *    彻底避免了栈替换导致的白边与重新挂载问题。
 * 2. 配合 beyondViewportPageCount = 4 预加载与保持状态，保留各标签的滚动位置与网络缓存。
 * 3. 双向同步：底栏点击驱动 Pager 滚动，手势滑动 Pager 同步底栏选中高亮。
 */
@Composable
internal fun MainContent(
    component: RootComponent,
    pagerState: PagerState,
    // 高-5：跨页恢复容器，由 createChild 在 Main child 组件初始化时接线（consume/register
    // 只执行一次）；快照存原始 ID 列表，恢复经仓库 illustsCache 回查。
    feedRestore: MainFeedRestore,
) {
    val skinPages = LocalSkinPages.current
    val isCouiSkin = skinPages != null
    val visibleDescriptors = remember(isCouiSkin) {
        resolveVisibleMainTabDescriptors(isCouiSkin)
    }
    val selectedTab by component.selectedTab.collectAsState()
    val mainLoginPromptedState = rememberSaveable { mutableStateOf(false) }
    val pagerFlingBehavior = if (isCouiSkin) {
        PagerDefaults.flingBehavior(state = pagerState)
    } else {
        PagerDefaults.flingBehavior(
            state = pagerState,
            snapAnimationSpec = PagerNavigationSpringSpec,
        )
    }
    val pagerNestedScrollConnection = if (isCouiSkin) {
        PagerDefaults.pageNestedScrollConnection(
            state = pagerState,
            orientation = Orientation.Horizontal,
        )
    } else {
        PagerGestureNestedScrollConnection
    }

    // 响应外部或底部导航栏点击驱动 Pager 平滑滚动
    LaunchedEffect(selectedTab, visibleDescriptors, isCouiSkin) {
        val targetIndex = visibleDescriptors.indexOfFirst { it.tab == selectedTab }
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
            if (kotlin.math.abs(pagerState.currentPage - targetIndex) > 1) {
                pagerState.scrollToPage(targetIndex)
            } else if (isCouiSkin) {
                pagerState.animateScrollToPage(targetIndex)
            } else {
                pagerState.springAnimateToPage(targetIndex)
            }
        }
    }

    // 响应用户手势滑动 Pager 同步组件状态
    LaunchedEffect(pagerState.currentPage, visibleDescriptors) {
        val currentTab = visibleDescriptors.getOrNull(pagerState.currentPage)?.tab ?: return@LaunchedEffect
        if (component.selectedTab.value != currentTab) {
            component.onPageSwiped(currentTab)
        }
    }

    // MIUIX 模式下同步 Pager 连续滑动位置给 iOS 液态玻璃底栏滑块，非手势态置空回归弹簧值。
    val tabGesturePosition = LocalTabGesturePosition.current
    LaunchedEffect(pagerState, isCouiSkin) {
        if (isCouiSkin) {
            tabGesturePosition.value = null
            return@LaunchedEffect
        }
        snapshotFlow {
            if (pagerState.isScrollInProgress) {
                pagerState.currentPage + pagerState.currentPageOffsetFraction
            } else {
                null
            }
        }.collect { position ->
            tabGesturePosition.value = position
        }
    }

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = (visibleDescriptors.size - 1).coerceAtLeast(0),
        modifier = Modifier
            .fillMaxSize()
            .pagerGestureOverride(
                pagerState = pagerState,
                flingBehavior = pagerFlingBehavior,
                enabled = !isCouiSkin,
            ),
        userScrollEnabled = isCouiSkin,
        flingBehavior = pagerFlingBehavior,
        pageNestedScrollConnection = pagerNestedScrollConnection,
    ) { page ->
        val descriptor = visibleDescriptors[page]
        // 离屏标签页保持组合以缓存列表，但只有可见页允许登记浮动底栏的正文采样源与触发首次登录引导。
        CompositionLocalProvider(
            LocalMainTabPageActive provides (page == pagerState.currentPage),
            LocalMainLoginPromptedState provides mainLoginPromptedState,
        ) {
            if (skinPages != null) {
                // 皮肤接缝收敛在页面宿主：COUI 标签走皮肤实现，皮肤关闭时走下方 else 分支的 MIUIX 页面。
                skinPages.mainTabPage(
                    tab = descriptor.tab,
                    component = component,
                    feedRestore = feedRestore,
                )
            } else {
                descriptor.content(component, feedRestore)
            }
        }
    }
}

@Composable
internal fun renderIllustDetail(
    component: IllustDetailComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.illustDetail(
            illustId = component.illustId,
            onBack = { component.onBack() },
            onUserClick = component.onUserClick,
            onCommentsClick = component.onCommentsClick,
            onRelatedIllustsClick = component.onRelatedIllustsClick,
            onIllustSeriesClick = component.onIllustSeriesClick,
            onTagClick = component.onTagClick,
            onIllustClick = component.onIllustClick,
            onNovelClick = component.onNovelClick,
        )
    } else {
        IllustDetailScreen(
            illustId = component.illustId,
            // Screen 的 onBack 为 () -> Unit，组件回调返回消费与否的 Boolean，此处丢弃返回值。
            onBack = { component.onBack() },
            onUserClick = component.onUserClick,
            onCommentsClick = component.onCommentsClick,
            onRelatedIllustsClick = component.onRelatedIllustsClick,
            onIllustSeriesClick = component.onIllustSeriesClick,
            onTagClick = component.onTagClick,
            onIllustClick = component.onIllustClick,
            onNovelClick = component.onNovelClick,
        )
    }
}

@Composable
internal fun renderUserDetail(
    component: UserDetailComponent,
    root: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.userDetail(
            userId = component.userId,
            pageState = component.pageState,
            onBack = root::onBack,
            onIllustClick = root::onIllustClicked,
            onFollowListClick = root::onUserFollowListClicked,
            onFollowerListClick = root::onUserFollowerListClicked,
            onRelatedUsersClick = root::onUserRelatedListClicked,
            onUserNovelsClick = root::onUserNovelListClicked,
            initialTab = component.config.initialTab,
        )
    } else {
        UserDetailScreen(
            userId = component.userId,
            pageState = component.pageState,
            onBack = root::onBack,
            onIllustClick = root::onIllustClicked,
            onFollowListClick = root::onUserFollowListClicked,
            onFollowerListClick = root::onUserFollowerListClicked,
            onRelatedUsersClick = root::onUserRelatedListClicked,
            onUserNovelsClick = root::onUserNovelListClicked,
            initialTab = component.config.initialTab,
        )
    }
}

@Composable
internal fun renderLogin(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.login(
            onBack = component::onBack,
            onLoginSuccess = component::onLoginSuccess,
            onNetworkSettingClick = component::onNetworkSettingClicked,
        )
    } else {
        LoginScreen(
            onBack = component::onBack,
            onLoginSuccess = component::onLoginSuccess,
            onNetworkSettingClick = component::onNetworkSettingClicked,
        )
    }
}

@Composable
internal fun renderComments(
    instance: Config.Comments,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.comments(
            illustId = instance.illustId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
            isNovel = instance.isNovel,
        )
    } else {
        CommentsScreen(
            illustId = instance.illustId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
            isNovel = instance.isNovel,
        )
    }
}

@Composable
internal fun renderRelatedIllusts(
    instance: Config.RelatedIllusts,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.relatedIllusts(
            illustId = instance.illustId,
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    } else {
        RelatedIllustsScreen(
            illustId = instance.illustId,
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    }
}

@Composable
internal fun renderIllustSeries(
    instance: Config.IllustSeries,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.illustSeries(
            seriesId = instance.seriesId,
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    } else {
        IllustSeriesScreen(
            seriesId = instance.seriesId,
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    }
}

@Composable
internal fun renderUserFollowList(
    instance: Config.UserFollowList,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.userList(
            kind = CouiUserListKind.Following,
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    } else {
        UserFollowListScreen(
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    }
}

@Composable
internal fun renderUserFollowerList(
    instance: Config.UserFollowerList,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.userList(
            kind = CouiUserListKind.Followers,
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    } else {
        UserFollowerListScreen(
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    }
}

@Composable
internal fun renderRecomUserList(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.recomUser(
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    } else {
        RecomUserScreen(
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    }
}

@Composable
internal fun renderSettingsPage(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.settings(
            onBack = component::onBack,
            onAboutClick = component::onAboutClicked,
            onShieldClick = component::onShieldClicked,
            onLoginClick = component::onLoginClicked,
            onDownloadHistoryClick = component::onDownloadHistoryClicked,
            onThemeSettingClick = component::onThemeSettingClicked,
            onNetworkSettingClick = component::onNetworkSettingClicked,
            onDownloadSettingClick = component::onDownloadSettingClicked,
            onLayoutSettingClick = component::onLayoutSettingClicked,
            onLanguageSettingClick = component::onLanguageSettingClicked,
            onInteractionSettingClick = component::onInteractionSettingClicked,
            onQualitySettingClick = component::onQualitySettingClicked,
            onBookTagClick = component::onBookTagClicked,
            onUpdateSettingClick = component::onUpdateSettingClicked,
            onAccountEditClick = component::onAccountEditClicked,
            onHistoryClick = component::onHistoryClicked,
            onDownloadTaskClick = component::onDownloadTaskClicked,
            onMoreSettingsClick = component::onMoreSettingsClicked,
            onUserClick = { userId -> component.onUserClicked(userId, 0) },
            onUserBookmarksClick = { userId -> component.onUserClicked(userId, 1) },
            onAccountManageClick = component::onAccountManageClicked,
        )
    } else {
        SettingsScreen(
            onBack = component::onBack,
            onUserClick = { userId -> component.onUserClicked(userId, 0) },
            onUserBookmarksClick = { userId -> component.onUserClicked(userId, 1) },
            onAboutClick = component::onAboutClicked,
            onShieldClick = component::onShieldClicked,
            onLoginClick = component::onLoginClicked,
            onDownloadHistoryClick = component::onDownloadHistoryClicked,
            onThemeSettingClick = component::onThemeSettingClicked,
            onNetworkSettingClick = component::onNetworkSettingClicked,
            onDownloadSettingClick = component::onDownloadSettingClicked,
            onLayoutSettingClick = component::onLayoutSettingClicked,
            onLanguageSettingClick = component::onLanguageSettingClicked,
            onInteractionSettingClick = component::onInteractionSettingClicked,
            onQualitySettingClick = component::onQualitySettingClicked,
            onBookTagClick = component::onBookTagClicked,
            onUpdateSettingClick = component::onUpdateSettingClicked,
            onAccountEditClick = component::onAccountEditClicked,
            onAccountManageClick = component::onAccountManageClicked,
            onHistoryClick = component::onHistoryClicked,
            onDownloadTaskClick = component::onDownloadTaskClicked,
            onMoreSettingsClick = component::onMoreSettingsClicked,
        )
    }
}

@Composable
internal fun renderMoreSettings(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.moreSettings(
            onBack = component::onBack,
            onCopyTextSettingClick = component::onCopyTextSettingClicked,
            onWelcomePageSettingClick = component::onWelcomePageSettingClicked,
            onGuideClick = component::onGuideClicked,
            onWidgetRecommendSettingClick = component::onWidgetRecommendSettingClicked,
            onDataExportClick = component::onDataExportClicked,
            onBoardClick = component::onBoardClicked,
        )
    } else {
        MoreSettingsScreen(
            onBack = component::onBack,
            onCopyTextSettingClick = component::onCopyTextSettingClicked,
            onWelcomePageSettingClick = component::onWelcomePageSettingClicked,
            onGuideClick = component::onGuideClicked,
            onWidgetRecommendSettingClick = component::onWidgetRecommendSettingClicked,
            onDataExportClick = component::onDataExportClicked,
            onBoardClick = component::onBoardClicked,
        )
    }
}

@Composable
internal fun renderSearch(
    instance: Config.Search,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.search(
            initialQuery = instance.query,
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onNovelClick = component::onNovelClicked,
        )
    } else {
        SearchScreen(
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onNovelClick = component::onNovelClicked,
            initialQuery = instance.query,
        )
    }
}

@Composable
internal fun renderDownloadHistory(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.downloadHistory(
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    } else {
        DownloadHistoryScreen(
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    }
}

@Composable
internal fun renderShield(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.shield(
            onBack = component::onBack,
        )
    } else {
        ShieldScreen(
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderAISetting(
    instance: Config.AISetting,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.aiSetting(
            showAI = instance.showAI,
            onBack = component::onBack,
        )
    } else {
        UserShowAISettingScreen(
            showAI = instance.showAI,
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderThemeSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.themeSetting(
            onBack = onBack,
        )
    } else {
        ThemeSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderNetworkSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.networkSetting(
            onBack = onBack,
        )
    } else {
        NetworkSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderDownloadSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.downloadSetting(
            onBack = onBack,
        )
    } else {
        DownloadSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderLayoutSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.layoutSetting(
            onBack = onBack,
        )
    } else {
        LayoutSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderLanguageSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.languageSetting(
            onBack = onBack,
        )
    } else {
        LanguageSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderWidgetRecommendSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.widgetRecommend(
            onBack = onBack,
        )
    } else {
        WidgetRecommendSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderInteractionSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.interactionSetting(
            onBack = onBack,
        )
    } else {
        InteractionSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderUpdateSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.updateSetting(
            onBack = onBack,
        )
    } else {
        UpdateSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderAccountEdit(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.accountEdit(
            onBack = component::onBack,
        )
    } else {
        AccountEditScreen(
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderHistory(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.history(
            onBack = component::onBack,
            onIllustClick = { component.onIllustClicked(it) },
            onNovelClick = component::onNovelClicked,
        )
    } else {
        HistoryScreen(
            onBack = component::onBack,
            // 历史记录使用 Long 保存作品 ID 以避免数据库溢出，
            // 导航层仍使用 Int，在此处做类型转换。
            onIllustClick = { component.onIllustClicked(it) },
            onNovelClick = component::onNovelClicked,
        )
    }
}

@Composable
internal fun renderDownloadTask(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.downloadTask(
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    } else {
        DownloadTaskScreen(
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
        )
    }
}

@Composable
internal fun renderDataExport(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.dataExport(
            onBack = { component.onBack() },
        )
    } else {
        DataExportScreen(
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderBoard(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.board(
            onBack = component::onBack,
        )
    } else {
        BoardScreen(
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderQualitySetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.qualitySetting(
            onBack = onBack,
        )
    } else {
        QualitySettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderCopyTextSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.copyTextSetting(
            onBack = onBack,
        )
    } else {
        CopyTextSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderWelcomePageSetting(
    onBack: () -> Unit,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.welcomePageSetting(
            onBack = onBack,
        )
    } else {
        WelcomePageSettingScreen(
            onBack = onBack,
        )
    }
}

@Composable
internal fun renderAbout(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.about(
            onBack = component::onBack,
            onThanksClick = component::onThanksClicked,
            onUpdateClick = component::onUpdateSettingClicked,
        )
    } else {
        AboutScreen(
            onBack = component::onBack,
            onThanksClick = component::onThanksClicked,
            onUpdateClick = component::onUpdateSettingClicked,
        )
    }
}

@Composable
internal fun renderBookTag(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.bookTag(
            onBack = component::onBack,
            onTagSearch = component::onSearchClicked,
        )
    } else {
        BookTagScreen(
            onBack = component::onBack,
            onTagSearch = component::onSearchClicked,
        )
    }
}

@Composable
internal fun renderThanks(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.thanks(
            onBack = component::onBack,
        )
    } else {
        ThanksScreen(
            onBack = component::onBack,
        )
    }
}

@Composable
internal fun renderSpotlightDetail(
    instance: Config.SpotlightDetail,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.spotlightDetail(
            article = instance.article,
            onBack = { component.onBack() },
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onArticleClick = component::onSpotlightArticleClicked,
        )
    } else {
        SpotlightDetailScreen(
            article = instance.article,
            onBack = component::onBack,
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onArticleClick = component::onSpotlightArticleClicked,
        )
    }
}

@Composable
internal fun renderGuide(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.guide(
            onLoginClick = { component.onLoginClicked() },
            onFinish = { component.onGuideFinished() },
        )
    } else {
        GuideScreen(
            onLoginClick = component::onLoginClicked,
            onFinish = component::onGuideFinished,
        )
    }
}

@Composable
internal fun renderAccountManage(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.accountManage(
            onBack = component::onBack,
            onAddAccount = component::onLoginClicked,
        )
    } else {
        AccountManageScreen(
            onBack = component::onBack,
            onAddAccount = component::onLoginClicked,
        )
    }
}

@Composable
internal fun renderNovel(
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    val pageState = component.novelBrowsePageState
    if (skinPages != null) {
        skinPages.novel(
            pageState = pageState,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onUserClick = component::onUserClicked,
        )
    } else {
        NovelScreen(
            pageState = pageState,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onUserClick = component::onUserClicked,
        )
    }
}

@Composable
internal fun renderNovelViewer(
    instance: Config.NovelViewer,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.novelViewer(
            novelId = instance.novelId,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onCommentsClick = component::onNovelCommentsClicked,
        )
    } else {
        NovelViewerScreen(
            novelId = instance.novelId,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onIllustClick = component::onIllustClicked,
            onUserClick = component::onUserClicked,
            onCommentsClick = component::onNovelCommentsClicked,
        )
    }
}

@Composable
internal fun renderUserRelatedList(
    instance: Config.UserRelatedList,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.userList(
            kind = CouiUserListKind.Related,
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    } else {
        UserRelatedListScreen(
            userId = instance.userId,
            onBack = component::onBack,
            onUserClick = component::onUserClicked,
        )
    }
}

@Composable
internal fun renderUserNovelList(
    instance: Config.UserNovelList,
    component: RootComponent,
) {
    val skinPages = LocalSkinPages.current
    if (skinPages != null) {
        skinPages.userNovelList(
            userId = instance.userId,
            authorName = instance.authorName,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onUserClick = component::onUserClicked,
        )
    } else {
        UserNovelListScreen(
            userId = instance.userId,
            authorName = instance.authorName,
            onBack = component::onBack,
            onNovelClick = component::onNovelClicked,
            onUserClick = component::onUserClicked,
        )
    }
}
