package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.repository.UserRepository
import com.perol.pixez.shared.data.repository.filterIllustsBySettings
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.ui.components.EmptyPlaceholder
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.IllustStaggeredGrid
import com.perol.pixez.shared.ui.components.LocalBottomBarContentPadding
import com.perol.pixez.shared.ui.components.MiuixGlassTabRowInContent
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.IllustPagedListState
import com.perol.pixez.shared.ui.state.IllustPagedPage
import com.perol.pixez.shared.ui.state.UserDetailPageState
import com.perol.pixez.shared.ui.state.sanitizeBookmarkRestrictIndex
import com.perol.pixez.shared.ui.state.visibleBookmarkRestrictCount
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.VariableSymbol

/**
 * 用户详情页的 Tab 区块集合：作品列表、收藏列表（公开/私密）与共用的列表状态容器。
 *
 * 资料区与「作品 / 收藏」主 TabRow 由宿主在两页签外部共享；这里只承载各页签正文与
 * 收藏下的「公开 / 私密」次级 TabRow。
 */

/**
 * 作品 Tab：加载并展示用户作品列表。
 */
@Composable
internal fun UserWorksTab(
    userId: Long,
    pageState: UserDetailPageState,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    onIllustClick: (Long) -> Unit,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    // retryCount 自增（错误重试 / 下拉刷新）触发重新加载。
    var retryCount by rememberSaveable(userId) { mutableIntStateOf(0) }

    // 优先复用保留状态里的实例：栈换层重建组合后仍是同一份分页数据，loadFirst 缓存早退不发请求。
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
    LaunchedEffect(userId, retryCount, filterChangeVersion) {
        if (listState.refilterIfChanged()) return@LaunchedEffect
        listState.loadFirst(force = retryCount > 0)
    }

    fun loadMore() {
        coroutineScope.launch {
            listState.loadMore()
        }
    }

    val strings = LocalStrings.current

    IllustTabBody(
        illusts = listState.filteredIllusts,
        initialError = listState.initialError,
        hasMore = listState.nextUrl != null,
        isLoadingMore = listState.isLoadingMore,
        loadMoreError = listState.loadMoreError,
        header = null,
        gridState = gridState,
        onLoadMore = ::loadMore,
        onIllustClick = onIllustClick,
        onRetry = {
            retryCount++
            onRefresh()
        },
        emptyText = strings.userNoWorks,
        contentTopPadding = contentTopPadding,
        headerNestedScroll = headerNestedScroll,
        scrollBehavior = scrollBehavior,
        isRefreshing = isRefreshing,
        onRefresh = {
            retryCount++
            onRefresh()
        },
    )
}

/**
 * 收藏 Tab：加载并展示用户公开/私密收藏插画。
 */
@Composable
internal fun UserBookmarksTab(
    userId: Long,
    pageState: UserDetailPageState,
    isCurrentUser: Boolean,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    onIllustClick: (Long) -> Unit,
    repository: UserRepository,
    banRepository: BanRepository,
    settingsRepository: SettingsRepository,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    val strings = LocalStrings.current
    // 收藏可见性：0 = 公开(public)，1 = 私密(private)。
    // 私密收藏只对本人账号存在，他人主页隐藏入口避免误导。
    var selectedRestrictIndex by rememberSaveable(userId) { mutableIntStateOf(0) }
    val effectiveRestrictIndex = sanitizeBookmarkRestrictIndex(isCurrentUser, selectedRestrictIndex)
    val restrictTabs = remember(strings, isCurrentUser) {
        listOf(strings.userPublicRestrict, strings.userPrivateRestrict)
            .take(visibleBookmarkRestrictCount(isCurrentUser))
    }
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

    val filterChangeVersion2 = settingsRepository.filterChangeVersion.collectAsState().value
    LaunchedEffect(effectiveRestrictIndex, publicRetryCount, privateRetryCount, filterChangeVersion2) {
        val isPublic = effectiveRestrictIndex == 0
        val activeState = if (isPublic) publicState else privateState
        val activeRetryCount = if (isPublic) publicRetryCount else privateRetryCount
        if (activeState.refilterIfChanged()) return@LaunchedEffect
        activeState.loadFirst(force = activeRetryCount > 0)
    }

    fun loadMore() {
        val activeState = if (effectiveRestrictIndex == 0) publicState else privateState
        coroutineScope.launch {
            activeState.loadMore()
        }
    }

    // 他人主页只有公开收藏一个入口时不再渲染单项 TabRow。
    val bookmarkHeader: (@Composable () -> Unit)? = if (restrictTabs.size > 1) {
        {
            MiuixGlassTabRowInContent(
                tabs = restrictTabs,
                selectedTabIndex = effectiveRestrictIndex,
                onTabSelected = {
                    selectedRestrictIndex = sanitizeBookmarkRestrictIndex(isCurrentUser, it)
                },
                // 网格外层 contentPadding 已留左右 8.dp，此处补 8.dp 使总边距与主 TabRow（16.dp）对齐。
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    } else {
        null
    }

    val isPublic = effectiveRestrictIndex == 0
    val activeState = if (isPublic) publicState else privateState

    IllustTabBody(
        illusts = activeState.filteredIllusts,
        initialError = activeState.initialError,
        hasMore = activeState.nextUrl != null,
        isLoadingMore = activeState.isLoadingMore,
        loadMoreError = activeState.loadMoreError,
        header = bookmarkHeader,
        gridState = gridState,
        onLoadMore = ::loadMore,
        onIllustClick = onIllustClick,
        onRetry = {
            if (isPublic) publicRetryCount++ else privateRetryCount++
            onRefresh()
        },
        emptyText = if (isPublic) {
            strings.userNoBookmarks.format(strings.userPublicRestrict)
        } else {
            strings.userNoBookmarks.format(strings.userPrivateRestrict)
        },
        emptyIcon = MiuixIcons.Symbol.Favorites,
        contentTopPadding = contentTopPadding,
        headerNestedScroll = headerNestedScroll,
        scrollBehavior = scrollBehavior,
        isRefreshing = isRefreshing,
        onRefresh = {
            if (isPublic) publicRetryCount++ else privateRetryCount++
            onRefresh()
        },
    )
}

/**
 * Tab 内容通用容器：通过 [IllustStaggeredGrid] 的 `stateContent` 在同一网格实例内部渲染加载 / 空态 / 错误 / 列表，
 * 避免切换公开/私密时拆建外层容器导致 `header` 内的 TabRow 丢失首次切换动画。
 */
@Composable
internal fun IllustTabBody(
    illusts: List<Illust>?,
    initialError: Throwable?,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: Throwable?,
    header: (@Composable () -> Unit)? = null,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    onLoadMore: () -> Unit,
    onIllustClick: (Long) -> Unit,
    onRetry: () -> Unit,
    emptyText: String,
    emptyIcon: VariableSymbol = MiuixIcons.Symbol.Search,
    contentTopPadding: PaddingValues,
    headerNestedScroll: NestedScrollConnection,
    scrollBehavior: ScrollBehavior,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    val stateContent: (@Composable () -> Unit)? = when {
        illusts == null && initialError == null -> {
            {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator()
                }
            }
        }
        illusts != null && illusts.isEmpty() && !isLoadingMore -> {
            {
                EmptyPlaceholder(
                    message = emptyText,
                    icon = emptyIcon,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                )
            }
        }
        illusts == null -> {
            {
                ErrorPlaceholder(
                    error = initialError,
                    onRetry = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                )
            }
        }
        else -> null
    }
    val isListContent = stateContent == null
    val hasHeader = header != null
    val bottomPadding = LocalBottomBarContentPadding.current
    // 顶部留白读取来自宿主的活 PaddingValues，在测量期随折叠进度实时变化而不触发每帧重组。
    val gridContentPadding = remember(contentTopPadding, hasHeader, bottomPadding) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 8.dp
            override fun calculateTopPadding() =
                contentTopPadding.calculateTopPadding() + if (hasHeader) 4.dp else 8.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 8.dp
            override fun calculateBottomPadding() = bottomPadding
        }
    }

    PullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentTopPadding,
        topAppBarScrollBehavior = scrollBehavior,
    ) {
        IllustStaggeredGrid(
            topAppBarScrollBehavior = scrollBehavior,
            illusts = if (isListContent) illusts.orEmpty() else emptyList(),
            onIllustClick = onIllustClick,
            state = gridState,
            header = header,
            stateContent = stateContent,
            // headerNestedScroll 位于 PullToRefresh 内层：下拉回顶后先展开资料区再展开顶栏/触发刷新。
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(headerNestedScroll),
            contentPadding = gridContentPadding,
            hasMore = if (isListContent) hasMore else false,
            isLoadingMore = if (isListContent) isLoadingMore else false,
            loadMoreError = if (isListContent) loadMoreError else null,
            isRefreshing = isRefreshing,
            onLoadMore = if (isListContent) onLoadMore else null,
        )
    }
}
