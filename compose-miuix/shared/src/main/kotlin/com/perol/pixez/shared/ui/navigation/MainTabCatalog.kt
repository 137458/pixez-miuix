package com.perol.pixez.shared.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.screens.HelloScreen
import com.perol.pixez.shared.ui.screens.NewScreen
import com.perol.pixez.shared.ui.screens.RankingScreen
import com.perol.pixez.shared.ui.screens.SearchScreen
import com.perol.pixez.shared.ui.screens.SpotlightScreen
import com.perol.pixez.shared.ui.state.MainFeedRestore
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.All
import top.yukonga.miuix.kmp.icon.symbol.Promotions
import top.yukonga.miuix.kmp.icon.symbol.Recent
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 单个一级标签的目录条目（nav13）：文案、图标与 Pager 页内容同表声明。
 *
 * 底栏 [MainBottomBar]、侧栏 [MainNavigationRail] 与 Pager（[MainContent]）共读本表，
 * 新增标签只需在 [MAIN_TAB_DESCRIPTORS] 加一行，不再逐处补表或补 when 分支。
 */
internal data class MainTabDescriptor(
    val tab: RootComponent.MainTab,
    /** 标签文案选择器：文案随语言变化，故按当前语言表求值而非存字符串字面量。 */
    val label: (AppStrings) -> String,
    val icon: ImageVector,
    /** Pager 页内容：参数与 [MainContent] 手头持有的跨页恢复容器一致。 */
    val content: @Composable (RootComponent, MainFeedRestore) -> Unit,
)

/**
 * 一级标签目录：顺序即 [RootComponent.MAIN_TAB_ORDER]，底栏/侧栏/Pager 共用同一份声明。
 */
internal val MAIN_TAB_DESCRIPTORS: List<MainTabDescriptor> = listOf(
    MainTabDescriptor(
        tab = RootComponent.MainTab.Hello,
        label = { it.tabRecommend },
        icon = MiuixIcons.Symbol.All.toImageVector(),
        content = { component, feedRestore ->
            HelloScreen(
                onIllustClick = component::onIllustClicked,
                onUserClick = component::onUserClicked,
                onSettingsClick = component::onSettingsClicked,
                onLoginClick = component::onLoginClicked,
                onRecomUserClick = component::onRecomUserListClicked,
                onNovelBrowseClick = component::onNovelBrowseClicked,
                feedRestore = feedRestore.hello,
                reselectFlow = remember(component) {
                    component.reselectFlowOf(RootComponent.MainTab.Hello)
                },
            )
        },
    ),
    MainTabDescriptor(
        tab = RootComponent.MainTab.Search,
        label = { it.tabSearch },
        icon = MiuixIcons.Symbol.Search.toImageVector(),
        content = { component, _ ->
            SearchScreen(
                onIllustClick = component::onIllustClicked,
                onUserClick = component::onUserClicked,
                onNovelClick = component::onNovelClicked,
            )
        },
    ),
    MainTabDescriptor(
        tab = RootComponent.MainTab.Ranking,
        label = { it.tabRanking },
        icon = MiuixIcons.Symbol.TopDownloads.toImageVector(),
        content = { component, feedRestore ->
            RankingScreen(
                onIllustClick = component::onIllustClicked,
                feedRestore = feedRestore.ranking,
            )
        },
    ),
    MainTabDescriptor(
        tab = RootComponent.MainTab.New,
        label = { it.tabNew },
        icon = MiuixIcons.Symbol.Recent.toImageVector(),
        content = { component, feedRestore ->
            NewScreen(
                onIllustClick = component::onIllustClicked,
                onUserClick = component::onUserClicked,
                onLoginClick = component::onLoginClicked,
                onSeriesClick = component::onIllustSeriesClicked,
                feedRestore = feedRestore.newFeed,
                reselectFlow = remember(component) {
                    component.reselectFlowOf(RootComponent.MainTab.New)
                },
            )
        },
    ),
    MainTabDescriptor(
        tab = RootComponent.MainTab.Spotlight,
        label = { it.tabSpotlight },
        icon = MiuixIcons.Symbol.Promotions.toImageVector(),
        content = { component, _ ->
            SpotlightScreen(
                onArticleClick = component::onSpotlightArticleClicked,
            )
        },
    ),
)

/**
 * 解析当前皮肤在主页 Pager 与底栏中展示的标签列表。
 *
 * COUI 皮肤采用官方 3 段式底栏结构（中间胶囊 + 右侧圆形搜索按钮），搜索入口独立在右侧按钮，
 * 因此中间胶囊与主页 Pager 只保留 `[Hello, Ranking, New, Spotlight]` 4 个标签；
 * HyperOS 皮肤保留全部 5 个标签。
 */
internal fun resolveVisibleMainTabDescriptors(isCouiSkin: Boolean): List<MainTabDescriptor> =
    if (isCouiSkin) {
        MAIN_TAB_DESCRIPTORS.filter { it.tab != RootComponent.MainTab.Search }
    } else {
        MAIN_TAB_DESCRIPTORS
    }

/**
 * 将当前激活标签映射到可见标签列表的索引，不在列表中（如 COUI 皮肤下从历史状态切入）时收敛到 0。
 */
internal fun resolveMainTabIndex(
    descriptors: List<MainTabDescriptor>,
    activeTab: RootComponent.MainTab,
): Int = descriptors.indexOfFirst { it.tab == activeTab }.coerceAtLeast(0)
