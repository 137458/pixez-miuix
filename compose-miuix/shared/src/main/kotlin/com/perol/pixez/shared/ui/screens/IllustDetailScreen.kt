package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.perol.pixez.shared.ui.components.DetailImageBoundsTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustTag
import com.perol.pixez.shared.data.model.isR18
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.repository.BookmarkRepository
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.HistoryRepository
import com.perol.pixez.shared.data.repository.IllustRepository
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalBookmarkRepository
import com.perol.pixez.shared.ui.LocalDownloadRepository
import com.perol.pixez.shared.ui.LocalHistoryRepository
import com.perol.pixez.shared.ui.LocalIllustRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.IllustClipboard
import com.perol.pixez.shared.platform.IllustShare
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.state.CollapseGesture
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.LocalSharedBoundsRegistry
import com.perol.pixez.shared.ui.navigation.animation.ProvideTransitionViewportScope
import com.perol.pixez.shared.ui.navigation.animation.cardExpandDetailChromeAlpha
import com.perol.pixez.shared.ui.navigation.animation.system.LocalSystemTransitionSessionToken
import com.perol.pixez.shared.ui.navigation.animation.system.SystemIllustCardTransition
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 平板模式档位：0 = V:H 跟随屏幕方向，1 = V:V 强制竖排，2 = H:H 强制横排。 */
internal const val PAD_MODE_FOLLOW_ORIENTATION = 0
internal const val PAD_MODE_FORCE_VERTICAL = 1
internal const val PAD_MODE_FORCE_HORIZONTAL = 2

/** 横排双栏信息列宽度上限（dp）：图片列占剩余宽度，信息列不超过该值。 */
private const val DETAIL_HORIZONTAL_INFO_COLUMN_MAX_WIDTH_DP = 360

/** 横排双栏信息列占可用宽度的比例上限：窄屏强制横排时按比例收缩，保证图片列仍有可用宽度。 */
private const val DETAIL_HORIZONTAL_INFO_COLUMN_WIDTH_FRACTION = 0.42f

/**
 * 平板模式 → 作品详情页是否采用横排双栏（左图右文）。
 *
 * 0（V:H）跟随屏幕方向；1（V:V）强制竖排；2（H:H）强制横排；
 * 越界值（负数、3 及以上）一律兜底为跟随方向，本仓库不允许出现空白页。
 */
internal fun shouldUseDetailHorizontalLayout(padMode: Int, isLandscape: Boolean): Boolean =
    when (padMode) {
        PAD_MODE_FORCE_VERTICAL -> false
        PAD_MODE_FORCE_HORIZONTAL -> true
        PAD_MODE_FOLLOW_ORIENTATION -> isLandscape
        else -> isLandscape
    }

/**
 * 横排双栏的信息列宽度（dp）：上限 360dp，窄屏强制横排时按容器宽度比例收缩，
 * 两栏都允许收缩，图片列始终留有可用宽度。
 */
internal fun resolveDetailHorizontalInfoColumnWidthDp(containerWidthDp: Float): Float =
    minOf(
        DETAIL_HORIZONTAL_INFO_COLUMN_MAX_WIDTH_DP.toFloat(),
        containerWidthDp * DETAIL_HORIZONTAL_INFO_COLUMN_WIDTH_FRACTION,
    ).coerceAtLeast(0f)

/**
 * 作品详情页：沉浸式大图展示、单一大标题、高对比度 MIUIX Card 容器与胶囊标签（Capsule Chips）。
 *
 * 当开启 [SettingsRepository.swipeChangeArtwork] 时，通过 HorizontalPager 支持左右滑动切换关联作品。
 */
@Composable
fun IllustDetailScreen(
    illustId: Long,
    onBack: () -> Unit,
    onUserClick: (Long) -> Unit,
    onCommentsClick: (Long) -> Unit,
    onRelatedIllustsClick: (Long) -> Unit,
    onIllustSeriesClick: (Long) -> Unit,
    onTagClick: (String) -> Unit,
    onIllustClick: ((Long) -> Unit)? = null,
    onNovelClick: ((Long) -> Unit)? = null,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val repository = LocalIllustRepository.current
    val bookmarkRepository = LocalBookmarkRepository.current
    val downloadRepository = LocalDownloadRepository.current
    val banRepository = LocalBanRepository.current
    val historyRepository = LocalHistoryRepository.current
    val settings = LocalSettingsRepository.current
    val swipeChangeArtwork = settings.swipeChangeArtwork
    val sharedBoundsRegistry = LocalSharedBoundsRegistry.current
    val sessionToken = LocalSystemTransitionSessionToken.current

    DisposableEffect(sharedBoundsRegistry, illustId) {
        onDispose {
            sharedBoundsRegistry.onDetailDisposed(originIllustId = illustId)
        }
    }

    if (swipeChangeArtwork) {
        val relatedState = produceState<List<Long>>(initialValue = emptyList(), illustId) {
            val list = suspendRunCatchingNonCancel { repository.getIllustRelated(illustId) }
                .onFailure { Napier.w(tag = "IllustRelated", throwable = it) { "加载相关作品失败 illustId=$illustId" } }
                .getOrNull().orEmpty()
            value = list.map { it.id }.filter { it != illustId }
        }
        val idList = remember(illustId, relatedState.value) {
            listOf(illustId) + relatedState.value
        }
        val pagerState = rememberPagerState(initialPage = 0, pageCount = { idList.size })
        val currentDisplayedId = idList.getOrElse(pagerState.currentPage) { illustId }

        LaunchedEffect(sharedBoundsRegistry, illustId, currentDisplayedId, sessionToken) {
            sharedBoundsRegistry.updateDisplayedIllustId(
                originIllustId = illustId,
                displayedIllustId = currentDisplayedId,
            )
            SystemIllustCardTransition.updateDisplayedIllust(sessionToken, currentDisplayedId, originIllustId = illustId)
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            key = { idList[it] },
        ) { page ->
            IllustDetailSingleContent(
                illustId = idList[page],
                isCurrentPage = (pagerState.currentPage == page),
                onBack = onBack,
                onUserClick = onUserClick,
                onCommentsClick = onCommentsClick,
                onRelatedIllustsClick = onRelatedIllustsClick,
                onIllustSeriesClick = onIllustSeriesClick,
                onTagClick = onTagClick,
                repository = repository,
                bookmarkRepository = bookmarkRepository,
                downloadRepository = downloadRepository,
                banRepository = banRepository,
                historyRepository = historyRepository,
                onIllustClick = onIllustClick,
                onNovelClick = onNovelClick,
            )
        }
    } else {
        LaunchedEffect(sharedBoundsRegistry, illustId, sessionToken) {
            sharedBoundsRegistry.updateDisplayedIllustId(
                originIllustId = illustId,
                displayedIllustId = illustId,
            )
            SystemIllustCardTransition.updateDisplayedIllust(sessionToken, illustId, originIllustId = illustId)
        }

        IllustDetailSingleContent(
            illustId = illustId,
            isCurrentPage = true,
            onBack = onBack,
            onUserClick = onUserClick,
            onCommentsClick = onCommentsClick,
            onRelatedIllustsClick = onRelatedIllustsClick,
            onIllustSeriesClick = onIllustSeriesClick,
            onTagClick = onTagClick,
            repository = repository,
            bookmarkRepository = bookmarkRepository,
            downloadRepository = downloadRepository,
            banRepository = banRepository,
            historyRepository = historyRepository,
            onIllustClick = onIllustClick,
            onNovelClick = onNovelClick,
        )
    }
}

/**
 * 作品详情页局部布尔开关（如收藏、关注）的远端同步决策：
 * 仅在尚未产生本地交互变更且远端返回非空值时对齐服务端状态，避免网刷覆盖乐观/本地状态。
 */
internal fun resolveSyncedDetailToggle(
    currentValue: Boolean,
    hasLocalChange: Boolean,
    remoteValue: Boolean?,
): Boolean = if (!hasLocalChange && remoteValue != null) remoteValue else currentValue

internal class DetailToggleHandle(
    val value: Boolean,
    val setLocal: (Boolean) -> Unit,
)

/**
 * 维系作品详情页的局部布尔状态，并在未产生本地变更时随远端详情数据对齐。
 */
@Composable
internal fun rememberSyncedDetailToggle(
    key: Any?,
    remoteValue: Boolean?,
): DetailToggleHandle {
    var value by rememberSaveable(key) { mutableStateOf(remoteValue ?: false) }
    var hasLocalChange by rememberSaveable(key) { mutableStateOf(false) }

    LaunchedEffect(key, remoteValue) {
        value = resolveSyncedDetailToggle(
            currentValue = value,
            hasLocalChange = hasLocalChange,
            remoteValue = remoteValue,
        )
    }

    return DetailToggleHandle(
        value = value,
        setLocal = { newValue ->
            value = newValue
            hasLocalChange = true
        },
    )
}

@Composable
private fun IllustDetailSingleContent(
    illustId: Long,
    isCurrentPage: Boolean = true,
    onBack: () -> Unit,
    onUserClick: (Long) -> Unit,
    onCommentsClick: (Long) -> Unit,
    onRelatedIllustsClick: (Long) -> Unit,
    onIllustSeriesClick: (Long) -> Unit,
    onTagClick: (String) -> Unit,
    repository: IllustRepository,
    bookmarkRepository: BookmarkRepository,
    downloadRepository: DownloadRepository,
    banRepository: BanRepository,
    historyRepository: HistoryRepository,
    onIllustClick: ((Long) -> Unit)? = null,
    onNovelClick: ((Long) -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val settings = LocalSettingsRepository.current
    val changeVersion = settings.changeVersion.collectAsState().value

    // retryCount 作为 produceState 的 key，点击重试时自增触发重新加载。
    var retryCount by rememberSaveable { mutableIntStateOf(0) }

    val cachedIllust = remember(illustId) { repository.getCachedIllust(illustId) }

    val state = produceState<Result<Illust>?>(
        initialValue = cachedIllust?.let { Result.success(it) },
        illustId,
        repository,
        retryCount,
    ) {
        value = suspendRunCatchingNonCancel { repository.getIllustDetail(illustId) }
    }

    val result = state.value
    val illust = result?.getOrNull()

    // 成功加载插画详情时，自动异步写入本地浏览历史（仅当前展示页写入，避免预加载污染历史）
    LaunchedEffect(illust, isCurrentPage) {
        if (illust != null && isCurrentPage) {
            suspendRunCatchingNonCancel {
                historyRepository.insert(illust)
            }
        }
    }

    val bookmarkState = rememberSyncedDetailToggle(key = illustId, remoteValue = illust?.isBookmarked)
    val isBookmarked = bookmarkState.value
    // 进行中标志使用 remember 而非 rememberSaveable：进程恢复后协程不会恢复，避免按钮被永久禁用。
    var isBookmarkLoading by remember { mutableStateOf(false) }
    var bookmarkError by rememberSaveable { mutableStateOf<String?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    val toastSink = LocalToastSink.current
    var isBanned by rememberSaveable(illustId) { mutableStateOf(false) }
    var isTempView by rememberSaveable(illustId) { mutableStateOf(false) }
    var showMoreMenu by rememberSaveable(illustId) { mutableStateOf(false) }
    var fullScreenPageIndex by rememberSaveable(illustId) { mutableStateOf<Int?>(null) }
    val clipboard = remember { IllustClipboard() }
    val share = remember { IllustShare() }
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current

    // 页面进入或作品 ID 变化时，查询本地屏蔽记录；数据库异常时保持未屏蔽，避免崩溃。
    LaunchedEffect(illustId) {
        suspendRunCatchingNonCancel { banRepository.isBanIllust(illustId) }
            .onSuccess { isBanned = it }
    }

    val detailBackdrop = rememberBlurBackdrop()
    val listState = rememberLazyListState()
    // 横排双栏：图片列与信息列各自独立滚动，与单列态的 listState 互不干扰。
    val wideImageListState = rememberLazyListState()
    val wideInfoListState = rememberLazyListState()
    val density = LocalDensity.current
    // 直接依据 LazyListState 距顶部实际位置计算折叠进度，避免中途回拉提前清除顶部模糊（到顶才消失）。
    val scrollThresholdPx = with(density) { AppConstants.Layout.DETAIL_COLLAPSE_THRESHOLD_DP.dp.toPx() }

    val isRestricted = remember(illust, isBanned, settings.hIsNotAllow, changeVersion) {
        isBanned || (settings.hIsNotAllow == true && illust?.isR18() == true)
    }

    val sharedBoundsRegistry = LocalSharedBoundsRegistry.current
    val imageBoundsTracker = remember(illust?.id) { DetailImageBoundsTracker() }
    val isCardTransitionActive = sharedBoundsRegistry.activeTransitionIllustId != null
    val detailChromeAlpha = if (isCardTransitionActive) {
        com.perol.pixez.shared.ui.navigation.animation.cardExpandDetailChromeAlpha(
            sharedBoundsRegistry.activeTransitionExpansion,
        )
    } else {
        1f
    }

    ProvideTransitionViewportScope {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    imageBoundsTracker.viewportBounds = coords.boundsInWindow()
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        // 视口约束快照：大屏下图片收进内容列并限制显示高度（详见 resolveIllustDetailImageWidthPx）。
        val detailViewport = IllustDetailViewport(
            isWideScreen = maxWidth >= AppConstants.Layout.WIDE_SCREEN_MIN_WIDTH_DP.dp,
            containerWidthPx = constraints.maxWidth.toFloat(),
            containerHeightPx = constraints.maxHeight.toFloat(),
        )

        // 平板模式决定详情页排布方向：0 跟随屏幕方向 / 1 强制竖排 / 2 强制横排（越界值兜底为跟随方向）。
        // 宽度尚未测得（0dp）或无界时一律回退单列，避免出现零宽 / 无界宽度的空白页。
        val isHorizontalLayout = maxWidth != Dp.Infinity && maxWidth > 0.dp && shouldUseDetailHorizontalLayout(
            padMode = settings.padMode,
            isLandscape = maxWidth > maxHeight,
        )
        val infoColumnWidth = resolveDetailHorizontalInfoColumnWidthDp(maxWidth.value).dp
        val imageColumnWidth = (maxWidth - infoColumnWidth).coerceAtLeast(0.dp)
        // 横排双栏的图片列按自身列宽全出血渲染（不再套用整屏宽屏收列规则），避免图片溢出左栏。
        val imageViewport = if (isHorizontalLayout) {
            IllustDetailViewport(
                isWideScreen = false,
                containerWidthPx = with(density) { imageColumnWidth.toPx() },
                containerHeightPx = constraints.maxHeight.toFloat(),
            )
        } else {
            detailViewport
        }
        val activeImageListState = if (isHorizontalLayout) wideImageListState else listState
        // 折叠进度始终取「当前图片列」的实际位置：单列取 listState，横排双栏取图片列。
        val collapseProgressState = remember(scrollThresholdPx, isHorizontalLayout) {
            derivedStateOf {
                if (isHorizontalLayout) {
                    CollapseGesture.resolveCollapseProgress(
                        firstVisibleItemIndex = wideImageListState.firstVisibleItemIndex,
                        scrollOffset = wideImageListState.firstVisibleItemScrollOffset.toFloat(),
                        thresholdPx = scrollThresholdPx,
                    )
                } else {
                    CollapseGesture.resolveCollapseProgress(
                        firstVisibleItemIndex = listState.firstVisibleItemIndex,
                        scrollOffset = listState.firstVisibleItemScrollOffset.toFloat(),
                        thresholdPx = scrollThresholdPx,
                    )
                }
            }
        }
        when {
            result == null -> LoadingPlaceholder(modifier = Modifier.fillMaxSize())
            result.isSuccess && illust != null -> when {
                isRestricted && !isTempView -> BanPage(
                    name = illust.title,
                    onView = { isTempView = true },
                    modifier = Modifier.fillMaxSize(),
                )
                else -> {
                    val illustAspectRatio = remember(illust.width, illust.height) {
                        if (illust.width > 0 && illust.height > 0) {
                            (illust.width.toFloat() / illust.height.toFloat()).coerceIn(0.1f, 10.0f)
                        } else {
                            null
                        }
                    }

                    val detailActions = rememberIllustDetailActions(
                        illust = illust,
                        isBookmarked = isBookmarked,
                        isDownloading = isDownloading,
                        settings = settings,
                        strings = strings,
                        coroutineScope = coroutineScope,
                        repository = repository,
                        bookmarkRepository = bookmarkRepository,
                        downloadRepository = downloadRepository,
                        onBookmarkedChange = bookmarkState.setLocal,
                        onBookmarkLoadingChange = { isBookmarkLoading = it },
                        onBookmarkErrorChange = { bookmarkError = it },
                        onDownloadingChange = { isDownloading = it },
                        onToast = { data -> data?.let(toastSink) },
                    )

                    IllustDetailContentList(
                        illust = illust,
                        illustAspectRatio = illustAspectRatio,
                        viewport = imageViewport,
                        settings = settings,
                        listState = listState,
                        wideImageListState = wideImageListState,
                        wideInfoListState = wideInfoListState,
                        isHorizontalLayout = isHorizontalLayout,
                        imageColumnWidth = imageColumnWidth,
                        infoColumnWidth = infoColumnWidth,
                        detailBackdrop = detailBackdrop,
                        detailChromeAlpha = if (activeImageListState.firstVisibleItemIndex == 0) detailChromeAlpha else 1f,
                        repository = repository,
                        bookmarkRepository = bookmarkRepository,
                        isBookmarked = isBookmarked,
                        onBookmarkedChange = bookmarkState.setLocal,
                        downloadRepository = downloadRepository,
                        isDownloading = isDownloading,
                        coroutineScope = coroutineScope,
                        strings = strings,
                        onToast = { data -> data?.let(toastSink) },
                        onDownloadAll = detailActions::downloadAll,
                        onFullScreen = { fullScreenPageIndex = it },
                        onUserClick = onUserClick,
                        onCommentsClick = onCommentsClick,
                        onRelatedIllustsClick = onRelatedIllustsClick,
                        onIllustSeriesClick = onIllustSeriesClick,
                        onTagClick = onTagClick,
                        onBanTag = { tag ->
                            coroutineScope.launch {
                                suspendRunCatchingNonCancel {
                                    banRepository.insertBanTag(
                                        name = tag.name,
                                        translateName = tag.translatedName.orEmpty(),
                                    )
                                    settings.notifyFilterChanged()
                                }
                            }
                        },
                        onBookmarkTag = { tag ->
                            settings.bookTagList = appendBookTag(settings.bookTagList, tag.name)
                        },
                        onIllustClick = onIllustClick,
                        onNovelClick = onNovelClick,
                        imageBoundsTracker = imageBoundsTracker,
                    )
                }
            }
            else -> ErrorPlaceholder(
                error = result.exceptionOrNull(),
                onRetry = { retryCount++ },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // ── 顶部浮动导航栏（液态玻璃胶囊工具栏）──
        val isDarkTheme = MiuixTheme.colorScheme.surface.luminance() < 0.5f
        val bookmarkHeartScale = remember { androidx.compose.animation.core.Animatable(1f) }
        LaunchedEffect(isBookmarked) {
            if (isBookmarked) {
                bookmarkHeartScale.animateTo(
                    targetValue = 1.32f,
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = 0.35f,
                        stiffness = 700f,
                    ),
                )
                bookmarkHeartScale.animateTo(
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = 0.6f,
                        stiffness = 400f,
                    ),
                )
            }
        }

        val fullScreenPage = fullScreenPageIndex
        if (fullScreenPage == null && detailChromeAlpha > 0.001f) {
            IllustDetailTopBarSection(
                illust = illust,
                isBookmarked = isBookmarked,
                isBookmarkLoading = isBookmarkLoading,
                isDownloading = isDownloading,
                isBanned = isBanned,
                settings = settings,
                strings = strings,
                detailBackdrop = detailBackdrop,
                collapseProgressProvider = { collapseProgressState.value },
                bookmarkHeartScale = bookmarkHeartScale,
                coroutineScope = coroutineScope,
                repository = repository,
                bookmarkRepository = bookmarkRepository,
                downloadRepository = downloadRepository,
                banRepository = banRepository,
                onBookmarkedChange = bookmarkState.setLocal,
                onBookmarkLoadingChange = { isBookmarkLoading = it },
                onBookmarkErrorChange = { bookmarkError = it },
                onDownloadingChange = { isDownloading = it },
                onToast = { data -> data?.let(toastSink) },
                onBanSuccess = { isBanned = true },
                onBack = onBack,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .transitionTopBarOccluder()
                    .graphicsLayer { alpha = detailChromeAlpha },
            )
        } else if (fullScreenPage != null && illust != null) {
            IllustDetailFullScreenOverlay(
                illust = illust,
                pageIndex = fullScreenPage,
                settings = settings,
                repository = repository,
                downloadRepository = downloadRepository,
                detailBackdrop = detailBackdrop,
                onToast = toastSink,
                onDismiss = { fullScreenPageIndex = null },
                bookmarkRepository = bookmarkRepository,
                isBookmarked = isBookmarked,
                onBookmarked = { bookmarkState.setLocal(true) },
                imageBoundsTracker = imageBoundsTracker,
            )
        }

        // 收藏失败信息由 onBookmarkErrorChange 单独维护，转入全局 Toast 通道后清空。
        LaunchedEffect(bookmarkError) {
            bookmarkError?.let {
                toastSink(ToastData(it, ToastType.Error))
                bookmarkError = null
            }
        }
    }
    }
}

/**
 * 收藏标签写入语义：把标签名追加到 [SettingsRepository.bookTagList]。
 *
 * 已存在则忽略（去重），新增项追加到末尾（原有顺序不变）。两套皮肤共用，避免各写一份去重逻辑。
 */
internal fun appendBookTag(existing: List<String>, tag: String): List<String> =
    if (existing.contains(tag)) existing else existing + tag

/**
 * 作品详情页主列表：沉浸式图片页、作品信息卡、简介卡、标签卡与互动卡。
 *
 * 仅负责 LazyColumn 骨架与子组件编排，所有页面级状态由 [IllustDetailSingleContent] 通过参数下发。
 */
@Composable
private fun IllustDetailContentList(
    illust: Illust,
    illustAspectRatio: Float?,
    viewport: IllustDetailViewport,
    settings: SettingsRepository?,
    listState: LazyListState,
    wideImageListState: LazyListState,
    wideInfoListState: LazyListState,
    isHorizontalLayout: Boolean,
    imageColumnWidth: Dp,
    infoColumnWidth: Dp,
    detailBackdrop: LayerBackdrop?,
    detailChromeAlpha: Float = 1f,
    repository: IllustRepository,
    bookmarkRepository: BookmarkRepository,
    isBookmarked: Boolean,
    onBookmarkedChange: (Boolean) -> Unit,
    downloadRepository: DownloadRepository,
    isDownloading: Boolean,
    coroutineScope: CoroutineScope,
    strings: AppStrings,
    onToast: (ToastData?) -> Unit,
    onDownloadAll: () -> Unit,
    onFullScreen: (Int) -> Unit,
    onUserClick: (Long) -> Unit,
    onCommentsClick: (Long) -> Unit,
    onRelatedIllustsClick: (Long) -> Unit,
    onIllustSeriesClick: (Long) -> Unit,
    onTagClick: (String) -> Unit,
    onBanTag: (IllustTag) -> Unit,
    onBookmarkTag: (IllustTag) -> Unit,
    onIllustClick: ((Long) -> Unit)?,
    onNovelClick: ((Long) -> Unit)?,
    imageBoundsTracker: DetailImageBoundsTracker? = null,
) {
    val chromeModifier = if (detailChromeAlpha < 0.999f) {
        Modifier.graphicsLayer { alpha = detailChromeAlpha }
    } else {
        Modifier
    }
    val imageItems: LazyListScope.() -> Unit = {
        // 1. 沉浸式顶部大图（从屏幕最顶端开始渲染，消除生硬的一刀切顶栏）
        if (illust.metaPages.isNotEmpty()) {
            items(
                count = illust.metaPages.size,
                key = { "page_$it" },
                contentType = { "meta_page" },
            ) { pageIndex ->
                IllustDetailImagePage(
                    illust = illust,
                    pageIndex = pageIndex,
                    page = illust.metaPages[pageIndex],
                    illustAspectRatio = illustAspectRatio,
                    viewport = viewport,
                    settings = settings,
                    downloadRepository = downloadRepository,
                    coroutineScope = coroutineScope,
                    strings = strings,
                    onToast = onToast,
                    onPageClick = onFullScreen,
                    bookmarkRepository = bookmarkRepository,
                    isBookmarked = isBookmarked,
                    onBookmarkedChange = onBookmarkedChange,
                    imageBoundsTracker = imageBoundsTracker,
                )
            }
        } else {
            item(key = "single_page", contentType = "single_page") {
                IllustDetailSinglePageImage(
                    illust = illust,
                    illustAspectRatio = illustAspectRatio,
                    viewport = viewport,
                    settings = settings,
                    repository = repository,
                    downloadRepository = downloadRepository,
                    strings = strings,
                    onToast = onToast,
                    onPageClick = onFullScreen,
                    imageBoundsTracker = imageBoundsTracker,
                )
            }
        }
    }

    val infoItems: LazyListScope.() -> Unit = {
        // 2. 作品信息与画师卡片（单一清晰大标题、数据指标、画师头像名称与下载全部/系列入口）
        // 注意用 Column 而非 Box：卡片组件以「前置 Spacer + Card」平铺输出，Box 会把二者叠放导致卡片间距失效。
        item(key = "illust_info_card", contentType = "info_card") {
            Column(modifier = chromeModifier) {
                IllustDetailInfoCard(
                    illust = illust,
                    isDownloading = isDownloading,
                    strings = strings,
                    onUserClick = onUserClick,
                    onIllustSeriesClick = onIllustSeriesClick,
                    onDownloadAll = onDownloadAll,
                )
            }
        }

        // 3. 简介与文案卡片
        if (illust.caption.isNotBlank()) {
            item(key = "caption") {
                Column(modifier = chromeModifier) {
                    IllustDetailCaptionCard(
                        illust = illust,
                        strings = strings,
                        onUserClick = onUserClick,
                        onIllustClick = onIllustClick,
                        onIllustSeriesClick = onIllustSeriesClick,
                        onNovelClick = onNovelClick,
                        onTagClick = onTagClick,
                        onLinkClick = { url ->
                            // 简介为外部不可信输入，外链统一过 scheme 白名单，失败经页面 Toast 反馈。
                            openSafeUrl(url, strings, onError = { onToast(ToastData(it, ToastType.Error)) })
                        },
                    )
                }
            }
        }

        // 4. 标签卡片与胶囊包裹（Capsule Chips）
        if (illust.tags.isNotEmpty()) {
            item(key = "tags") {
                Column(modifier = chromeModifier) {
                    IllustDetailTagsCard(
                        tags = illust.tags,
                        strings = strings,
                        onTagClick = onTagClick,
                        onBanTag = onBanTag,
                        onBookmarkTag = onBookmarkTag,
                    )
                }
            }
        }

        // 5. 互动操作卡片（评论与相关作品）
        item(key = "interaction") {
            Column(modifier = chromeModifier) {
                IllustDetailInteractionCard(
                    illust = illust,
                    strings = strings,
                    onCommentsClick = onCommentsClick,
                    onRelatedIllustsClick = onRelatedIllustsClick,
                )
            }
        }
    }

    if (isHorizontalLayout) {
        // 横排双栏：左栏图片/多页查看区、右栏作品信息与互动入口，两栏各自独立滚动；
        // 顶部让出浮动顶栏高度，避免首屏内容被顶栏遮挡。
        val topBarReserve = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp
        Row(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = wideImageListState,
                modifier = Modifier
                    .width(imageColumnWidth)
                    .fillMaxHeight()
                    .blurBackdropSource(detailBackdrop),
                contentPadding = PaddingValues(top = topBarReserve),
            ) {
                imageItems()
            }
            LazyColumn(
                state = wideInfoListState,
                modifier = Modifier
                    .width(infoColumnWidth)
                    .fillMaxHeight()
                    .blurBackdropSource(detailBackdrop),
                contentPadding = PaddingValues(top = topBarReserve),
            ) {
                infoItems()
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .blurBackdropSource(detailBackdrop),
        ) {
            imageItems()
            infoItems()
        }
    }
}

/**
 * 屏蔽占位页。
 */
@Composable
private fun BanPage(
    name: String,
    onView: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "$name\n",
            style = MiuixTheme.textStyles.title2,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onView) {
            Text(text = strings.confirm)
        }
    }
}