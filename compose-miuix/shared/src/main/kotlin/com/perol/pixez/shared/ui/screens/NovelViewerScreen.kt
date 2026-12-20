package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perol.pixez.shared.data.model.Novel
import com.perol.pixez.shared.data.model.NovelWebResponse
import com.perol.pixez.shared.platform.HapticType
import com.perol.pixez.shared.platform.performHapticFeedback
import com.perol.pixez.shared.ui.LocalBookmarkRepository
import com.perol.pixez.shared.ui.LocalNovelHistoryRepository
import com.perol.pixez.shared.ui.LocalNovelRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.GlassMenuDivider
import com.perol.pixez.shared.ui.navigation.animation.ProvideTransitionViewportScope
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.GlassMenuIcons
import com.perol.pixez.shared.ui.mirrorInRtl
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.LocalSharedBoundsRegistry
import com.perol.pixez.shared.ui.navigation.animation.TransitionTarget
import com.perol.pixez.shared.ui.navigation.animation.TransitionTargetKind
import com.perol.pixez.shared.ui.navigation.animation.cardExpandDetailChromeAlpha
import com.perol.pixez.shared.ui.navigation.animation.commentsTransitionBounds
import com.perol.pixez.shared.ui.navigation.animation.illustTransitionBounds
import com.perol.pixez.shared.ui.state.NovelReadingProgressRestore
import com.perol.pixez.shared.ui.state.NovelReadingProgressWriter
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.utils.NovelContentParser
import com.perol.pixez.shared.utils.NovelSpan
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.theme.MiuixTheme

private sealed interface NovelViewState {
    data object Loading : NovelViewState
    data class Success(val data: NovelWebResponse) : NovelViewState
    data class Error(val message: String) : NovelViewState
}

/**
 * 阅读器渲染条目：标记解析结果按展示形态展开，
 * Text 段沿用按行 chunked(10) 切分以保持 LazyColumn 长文渲染性能。
 *
 * 与 [buildNovelViewerItems] 同为 internal：纯计算与 Screen 分离，便于 commonTest 直接断言
 * 分块与标记展开契约（同 resolveIllustDetailImageWidthPx 的可测范式）。
 */
internal sealed interface NovelViewerItem {
    data class TextChunk(val text: String) : NovelViewerItem
    data class Chapter(val title: String) : NovelViewerItem
    data object NewPageSpacer : NovelViewerItem
    data class JumpUriLink(val title: String, val url: String) : NovelViewerItem
    data class EmbeddedIllust(val illustId: Long, val key: String) : NovelViewerItem
    data class UploadedPicture(val imageId: String) : NovelViewerItem
    data class JumpRaw(val raw: String) : NovelViewerItem
}

/** 小说正文 → 渲染条目（纯函数）：每个标记展开为一个条目，Text 段按 10 行分块。 */
internal fun buildNovelViewerItems(novelText: String): List<NovelViewerItem> = buildList {
    for (span in NovelContentParser.parse(novelText)) {
        when (span) {
            is NovelSpan.Text ->
                span.text
                    .split("\n")
                    .chunked(10) { it.joinToString("\n") }
                    .forEach { chunk -> add(NovelViewerItem.TextChunk(chunk)) }
            is NovelSpan.Chapter -> add(NovelViewerItem.Chapter(span.title))
            NovelSpan.NewPage -> add(NovelViewerItem.NewPageSpacer)
            is NovelSpan.JumpUri -> add(NovelViewerItem.JumpUriLink(span.title, span.url))
            is NovelSpan.PixivImage -> add(NovelViewerItem.EmbeddedIllust(span.illustId, span.key))
            is NovelSpan.UploadedImage -> add(NovelViewerItem.UploadedPicture(span.imageId))
            is NovelSpan.Jump -> add(NovelViewerItem.JumpRaw(span.raw))
        }
    }
}

/**
 * 小说阅读器沉浸式界面。
 *
 * 遵循 Xiaomi HyperOS / MIUIX 视觉范式，支持正文富文本标记渲染（章节标题、分页符、
 * 内嵌插画、用户上传图、超链接）、动态字号缩放调节与系列章节前后跳转。
 */
@Composable
fun NovelViewerScreen(
    novelId: Long,
    onBack: () -> Unit,
    onNovelClick: (Long) -> Unit = {},
    onIllustClick: (Long) -> Unit = {},
    onUserClick: (Long) -> Unit = {},
    onCommentsClick: (Long) -> Unit = {},
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val novelRepository = LocalNovelRepository.current
    val bookmarkRepository = LocalBookmarkRepository.current
    val novelHistoryRepository = LocalNovelHistoryRepository.current
    val strings = LocalStrings.current
    val settings = LocalSettingsRepository.current
    val scope = rememberCoroutineScope()
    var state by remember(novelId) { mutableStateOf<NovelViewState>(NovelViewState.Loading) }
    // 详情接口与正文并行加载：仅用于收藏状态初值与浏览历史落库，
    // 加载失败不阻塞正文阅读（此时隐藏收藏按钮、不落历史），错误仅记日志。
    var novelDetail by remember(novelId) { mutableStateOf<Novel?>(null) }
    // 收藏状态为 UI 本地可变状态，详情接口返回只做初值。
    var isBookmarked by remember(novelId) { mutableStateOf(false) }
    var isBookmarkUpdating by remember(novelId) { mutableStateOf(false) }
    var loadRetryCount by remember(novelId) { mutableIntStateOf(0) }
    var showMoreMenu by remember(novelId) { mutableStateOf(false) }
    // 「更多」按钮在窗口坐标下的边界：玻璃弹层以此为展开起点。
    var moreAnchorBounds by remember(novelId) { mutableStateOf(Rect.Zero) }

    // 字号持久化与微调（基准 AppConstants.Novel.DEFAULT_FONT_SIZE_SP，范围 MIN_FONT_SIZE_SP ~ MAX_FONT_SIZE_SP）
    var fontSizeSp by remember(settings.novelFontSize) {
        mutableFloatStateOf(
            settings.novelFontSize.coerceIn(
                AppConstants.Novel.MIN_FONT_SIZE_SP,
                AppConstants.Novel.MAX_FONT_SIZE_SP,
            )
        )
    }

    val toastSink = LocalToastSink.current

    suspend fun loadNovel() = coroutineScope {
        state = NovelViewState.Loading
        launch {
            val result = suspendRunCatchingNonCancel {
                novelRepository.getNovelWebResource(novelId)
            }
            result.onSuccess { data ->
                state = NovelViewState.Success(data)
            }.onFailure { err ->
                Napier.e("加载小说正文失败 novelId=$novelId", err, tag = "NovelViewer")
                state = NovelViewState.Error(PixivApiErrorFormatter.format(err, strings))
            }
        }
        // 详情并行加载：成功后同步收藏初值并写入浏览历史；失败仅记日志，不影响正文展示。
        launch {
            val detailResult = suspendRunCatchingNonCancel {
                novelRepository.getNovelDetail(novelId)
            }
            detailResult.onSuccess { detail ->
                novelDetail = detail.novel
                isBookmarked = detail.novel.isBookmarked
                suspendRunCatchingNonCancel {
                    novelHistoryRepository.insert(detail.novel)
                }.onFailure { err ->
                    Napier.e("小说浏览历史写入失败 novelId=$novelId", err, tag = "NovelViewer")
                }
            }.onFailure { err ->
                Napier.e("加载小说详情失败 novelId=$novelId", err, tag = "NovelViewer")
            }
        }
    }

    // 收藏/取消收藏：点击普通收藏（私密与否跟随 defaultPrivateLike），
    // 长按强制私密收藏；已收藏时点击与长按均为取消收藏（对齐旧版 novel_bookmark_button）。
    fun toggleNovelBookmark(forcePrivate: Boolean) {
        val target = novelDetail ?: return
        if (target.id != novelId || isBookmarkUpdating) return
        isBookmarkUpdating = true
        scope.launch {
            try {
                val wasBookmarked = isBookmarked
                suspendRunCatchingNonCancel {
                    if (wasBookmarked) {
                        bookmarkRepository.deleteNovelBookmark(target.id)
                    } else {
                        bookmarkRepository.addNovelBookmark(
                            novelId = target.id,
                            isPrivate = if (forcePrivate) true else settings.defaultPrivateLike,
                        )
                    }
                }.onSuccess {
                    if (novelDetail?.id == target.id) {
                        performHapticFeedback(HapticType.Confirm)
                        isBookmarked = !wasBookmarked
                        if (!wasBookmarked) {
                            toastSink(ToastData(strings.bookmarked, ToastType.Success))
                        }
                    }
                }.onFailure { err ->
                    if (novelDetail?.id == target.id) {
                        performHapticFeedback(HapticType.Reject)
                        Napier.e("小说收藏操作失败 novelId=${target.id}", err, tag = "NovelViewer")
                        toastSink(ToastData(PixivApiErrorFormatter.format(err, strings), ToastType.Error))
                    }
                }
            } finally {
                if (novelDetail?.id == target.id) {
                    isBookmarkUpdating = false
                }
            }
        }
    }

    LaunchedEffect(novelId, loadRetryCount, novelRepository, novelHistoryRepository) {
        loadNovel()
    }

    val sharedBoundsRegistry = LocalSharedBoundsRegistry.current
    val transitionTarget = remember(novelId) {
        TransitionTarget(TransitionTargetKind.Novel, novelId)
    }
    DisposableEffect(sharedBoundsRegistry, transitionTarget) {
        sharedBoundsRegistry.updateDisplayedTarget(
            originTarget = transitionTarget,
            displayedTarget = transitionTarget,
        )
        onDispose {
            sharedBoundsRegistry.onDetailTargetDisposed(transitionTarget)
        }
    }
    val chromeAlphaModifier = Modifier.graphicsLayer {
        alpha = if (sharedBoundsRegistry.activeTransitionTarget == transitionTarget) {
            cardExpandDetailChromeAlpha(sharedBoundsRegistry.activeTransitionExpansion)
        } else {
            1f
        }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val webTitle = (state as? NovelViewState.Success)?.data?.title

    ProvideTransitionViewportScope {
    // 玻璃弹层需要与页面同尺寸的宿主（整页点外关闭、按窗口坐标定位）。
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            GlassTopAppBar(
                modifier = chromeAlphaModifier.transitionTopBarOccluder(),
                backdrop = backdrop,
                progressiveBlur = backdrop != null,
                title = novelDetail?.title?.takeIf { it.isNotBlank() }
                    ?: webTitle?.takeIf { it.isNotBlank() }
                    ?: strings.novelReaderTitle,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = strings.back,
                            modifier = Modifier.mirrorInRtl(),
                        )
                    }
                },
                actions = {
                    // 评论：跳转小说评论页。
                    GlassIconButton(
                        onClick = { onCommentsClick(novelId) },
                        modifier = Modifier.commentsTransitionBounds(
                            targetId = novelId,
                            isNovel = true,
                            cornerRadius = 20.dp,
                            respectSafeViewport = false,
                        ),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Messages),
                            contentDescription = strings.commentsTitle,
                        )
                    }
                    // 收藏：详情加载成功后显示；点击普通收藏，长按强制私密收藏。
                    if (novelDetail != null) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .combinedClickable(
                                    onClick = { toggleNovelBookmark(forcePrivate = false) },
                                    onLongClick = { toggleNovelBookmark(forcePrivate = true) },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(
                                    if (isBookmarked) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites,
                                ),
                                contentDescription = strings.bookmark,
                                tint = if (isBookmarked) {
                                    LocalAppExtraColors.current.bookmarkActive
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                    // 更多：字号、复制正文、分享与浏览器打开收进下拉菜单，
                    // 顶栏只保留评论 / 收藏 / 更多 3 个动作，避免窄屏挤压标题。
                    GlassIconButton(
                        onClick = { showMoreMenu = !showMoreMenu },
                        modifier = Modifier.onGloballyPositioned { moreAnchorBounds = it.boundsInWindow() },
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                            contentDescription = strings.menuMoreActions,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .blurBackdropSource(backdrop),
        ) {
            when (val st = state) {
                is NovelViewState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        InfiniteProgressIndicator(
                            modifier = Modifier.size(40.dp),
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
                is NovelViewState.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Card(modifier = Modifier.padding(24.dp)) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = st.message,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.error,
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = { loadRetryCount++ }) {
                                    Text(strings.retry)
                                }
                            }
                        }
                    }
                }
                is NovelViewState.Success -> {
                    val novelText = st.data.text
                    val seriesPrev = st.data.seriesNavigation?.prevNovel
                    val seriesNext = st.data.seriesNavigation?.nextNovel

                    // 标记解析 → 展示条目：Text 段沿用 chunked(10) 切分保持长文渲染性能。
                    val viewerItems = remember(novelText) {
                        if (novelText.isBlank()) emptyList() else buildNovelViewerItems(novelText)
                    }

                    // 阅读进度：恢复上次位置；恢复完成前不落库，避免把 0 覆盖真实进度。
                    // 按 novelId 建独立滚动状态：切换章节后不复用上一本的偏移。
                    val listState = remember(novelId) { LazyListState() }
                    var progressRestored by remember(novelId) { mutableStateOf(false) }
                    val progressWriter = remember(novelId, novelHistoryRepository) {
                        NovelReadingProgressWriter(
                            novelId = novelId,
                            backgroundScope = CoroutineScope(Dispatchers.IO),
                            saveProgress = novelHistoryRepository::saveReadingProgress,
                        )
                    }
                    LaunchedEffect(novelId) {
                        val restoreResult = progressWriter.restoreSavedProgress {
                            novelHistoryRepository.getReadingProgress(novelId)
                        }
                        when (restoreResult) {
                            is NovelReadingProgressRestore.Loaded -> {
                                restoreResult.progress?.let { saved ->
                                    suspendRunCatchingNonCancel {
                                        listState.scrollToItem(saved.blockIndex, saved.blockOffset)
                                    }
                                }
                                progressWriter.markRestored()
                                progressRestored = true
                            }
                            is NovelReadingProgressRestore.Failed -> {
                                // 不定位、不开放自动保存：保留已存旧位置，明确告知本次恢复失败。
                                toastSink(ToastData(strings.loadFailed, ToastType.Error))
                            }
                        }
                    }
                    // 页面离场取消防抖协程后，仍在途的旧写入不得覆盖此刻列表的最新位置。
                    DisposableEffect(novelId, listState, progressWriter) {
                        onDispose {
                            // 恢复门闩保存在该小说自己的保存器内；同实例换书时旧页仍按旧书状态收尾。
                            progressWriter.flush(
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset,
                            )
                        }
                    }
                    // 滚动停下后防抖落库；collectLatest 让连续滚动只写最后一次位置。
                    LaunchedEffect(novelId, progressRestored) {
                        if (!progressRestored) return@LaunchedEffect
                        snapshotFlow {
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                        }
                            .distinctUntilChanged()
                            .collectLatest { position ->
                                progressWriter.record(position.first, position.second)
                                delay(AppConstants.Novel.READING_PROGRESS_SAVE_DEBOUNCE_MILLIS)
                                suspendRunCatchingNonCancel {
                                    progressWriter.persistDebounced(position.first, position.second)
                                }
                            }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                                .fillMaxWidth()
                        ) {
                            SelectionContainer {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                                    contentPadding = PaddingValues(
                                        top = innerPadding.calculateTopPadding() + 12.dp,
                                        bottom = innerPadding.calculateBottomPadding() + 12.dp,
                                    ),
                                ) {
                                    item { Spacer(modifier = Modifier.height(16.dp)) }

                                    // 头部恒占首项：详情晚到也不改变正文下标，避免阅读进度恢复错位。
                                    item {
                                        val detail = novelDetail
                                        if (detail != null) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 18.dp),
                                            ) {
                                                Text(
                                                    text = detail.title,
                                                    style = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.Bold),
                                                    color = MiuixTheme.colorScheme.onSurface,
                                                )
                                                Spacer(modifier = Modifier.height(12.dp))
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { onUserClick(detail.user.id) }
                                                        .padding(vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    PixivAsyncImage(
                                                        model = detail.user.profileImageUrls.medium,
                                                        contentDescription = detail.user.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(36.dp)
                                                            .clip(CircleShape),
                                                    )
                                                    Column {
                                                        Text(
                                                            text = detail.user.name,
                                                            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                                                            color = MiuixTheme.colorScheme.onSurface,
                                                        )
                                                        Text(
                                                            text = detail.user.account,
                                                            style = MiuixTheme.textStyles.footnote1,
                                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(16.dp))
                                            }
                                        }
                                    }

                                    if (viewerItems.isEmpty()) {
                                        item {
                                            Text(
                                                text = strings.novelTextEmpty,
                                                style = MiuixTheme.textStyles.body2,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.padding(horizontal = 18.dp),
                                            )
                                        }
                                    } else {
                                        items(
                                            count = viewerItems.size,
                                            key = { index -> index },
                                            contentType = { index -> viewerItems[index]::class },
                                        ) { index ->
                                            val item = viewerItems[index]
                                            NovelViewerItemContent(
                                                item = item,
                                                webResource = st.data,
                                                fontSizeSp = fontSizeSp,
                                                onIllustClick = onIllustClick,
                                                onOpenUrl = { url ->
                                                    openSafeUrl(url, strings, onError = { message ->
                                                        toastSink(ToastData(message, ToastType.Error))
                                                    })
                                                },
                                            )
                                        }
                                    }

                                    // 系列上下章节导航
                                    if (seriesPrev != null || seriesNext != null) {
                                        item {
                                            Spacer(modifier = Modifier.height(24.dp))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 18.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                if (seriesPrev != null) {
                                                    Button(
                                                        onClick = { onNovelClick(seriesPrev.id) },
                                                        modifier = Modifier.weight(1f).height(44.dp),
                                                    ) {
                                                        Text(
                                                            text = strings.novelPrevChapter,
                                                            style = MiuixTheme.textStyles.footnote1,
                                                        )
                                                    }
                                                } else {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }

                                                if (seriesNext != null) {
                                                    Button(
                                                        onClick = { onNovelClick(seriesNext.id) },
                                                        modifier = Modifier.weight(1f).height(44.dp),
                                                    ) {
                                                        Text(
                                                            text = strings.novelNextChapter,
                                                            style = MiuixTheme.textStyles.footnote1,
                                                        )
                                                    }
                                                } else {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }

                                    item { Spacer(modifier = Modifier.height(32.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // 更多玻璃菜单：紧贴顶栏「更多」按钮下沿展开（右对齐），材质采样页面 backdrop。
    GlassDropdownPopup(
        show = showMoreMenu,
        onDismissRequest = { showMoreMenu = false },
        // 库按锚点上沿对齐面板：把锚点上沿下移到按钮底边，菜单即紧贴按钮下方。
        anchorBounds = moreAnchorBounds.copy(top = moreAnchorBounds.bottom),
        backdrop = backdrop,
    ) {
        buildNovelReaderMoreMenuEntries(
            strings = strings,
            fontSizeSp = fontSizeSp,
            currentText = (state as? NovelViewState.Success)?.data?.text,
            novelId = novelId,
            onFontSizeChange = { nextFontSizeSp ->
                fontSizeSp = nextFontSizeSp
                settings.novelFontSize = nextFontSizeSp
            },
            onToast = toastSink,
        ).forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) GlassMenuDivider()
            group.rows.forEach { row ->
                GlassPopupItem(
                    text = row.text,
                    icon = row.icon,
                    summary = row.summary,
                    enabled = row.enabled,
                    onClick = {
                        showMoreMenu = false
                        row.onClick?.invoke()
                    },
                )
            }
        }
    }
    }
    }
}

/**
 * 单条阅读器条目渲染：按条目类型选择正文 / 标题 / 分页留白 / 超链接 / 内嵌图样式。
 */
@Composable
private fun NovelViewerItemContent(
    item: NovelViewerItem,
    webResource: NovelWebResponse?,
    fontSizeSp: Float,
    onIllustClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    when (item) {
        is NovelViewerItem.TextChunk -> Text(
            text = item.text,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.65f).sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
        )

        is NovelViewerItem.Chapter -> Text(
            text = item.title,
            fontSize = (fontSizeSp + AppConstants.Novel.CHAPTER_TITLE_FONT_SIZE_DELTA_SP).sp,
            lineHeight = ((fontSizeSp + AppConstants.Novel.CHAPTER_TITLE_FONT_SIZE_DELTA_SP) * 1.4f).sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        )

        is NovelViewerItem.NewPageSpacer -> Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppConstants.Novel.NEW_PAGE_SPACING_DP.dp),
        )

        is NovelViewerItem.JumpUriLink -> Text(
            text = item.title,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.65f).sp,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clickable { onOpenUrl(item.url) },
        )

        // [jump:页码] 当前阅读器无分页概念，按原始文本兜底展示（对齐旧版行为）。
        is NovelViewerItem.JumpRaw -> Text(
            text = item.raw,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.65f).sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
        )

        is NovelViewerItem.EmbeddedIllust -> {
            // 映射键为 "作品ID-页码"；标记未带页码（如 "[pixivimage:12345]"）时兜底查 "12345-1"。
            val images = webResource?.illusts?.get(item.key)?.illust?.images
                ?: item.key.takeUnless { it.contains('-') }
                    ?.let { webResource?.illusts?.get("$it-1")?.illust?.images }
            val url = images?.let { it.medium ?: it.original ?: it.small }
            NovelEmbeddedImage(
                url = url,
                placeholderText = item.key,
                contentDescription = item.key,
                illustId = item.illustId,
                onClick = { onIllustClick(item.illustId) },
            )
        }

        is NovelViewerItem.UploadedPicture -> {
            // 取值顺序对齐旧版：128x128 → 1200x1200 → original。
            val urls = webResource?.images?.get(item.imageId)?.urls
            val url = urls?.let { it.size128 ?: it.size1200 ?: it.original }
            NovelEmbeddedImage(
                url = url,
                placeholderText = item.imageId,
                contentDescription = item.imageId,
                onClick = null,
            )
        }
    }
}

/**
 * 正文内嵌图片：映射未命中时渲染带键名的占位框，命中时经 PixivAsyncImage 渲染（自动补 Referer）。
 */
@Composable
private fun NovelEmbeddedImage(
    url: String?,
    placeholderText: String,
    contentDescription: String,
    illustId: Long? = null,
    onClick: (() -> Unit)?,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .height(AppConstants.Novel.EMBEDDED_IMAGE_HEIGHT_DP.dp)
            .illustTransitionBounds(
                illustId = illustId?.takeIf { it > 0L },
                cornerRadius = 12.dp,
            )
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceContainerHighest)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            PixivAsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = placeholderText,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 阅读器玻璃菜单的单行条目；图标以 [ImageVector] 承载，供 `GlassPopupItem` 渲染。
 */
private class NovelReaderMoreMenuRow(
    val text: String,
    val icon: ImageVector? = null,
    val summary: String? = null,
    val enabled: Boolean = true,
    val onClick: (() -> Unit)? = null,
)

/**
 * 一组阅读器菜单行；组间由玻璃菜单绘制分隔线。
 */
private class NovelReaderMoreMenuGroup(
    val rows: List<NovelReaderMoreMenuRow>,
)

/**
 * 阅读器更多菜单：字号档位与正文操作收进下拉，顶栏只留核心动作。
 * 字号项超出上下限时置灰，避免点击无反馈。
 */
private fun buildNovelReaderMoreMenuEntries(
    strings: AppStrings,
    fontSizeSp: Float,
    currentText: String?,
    novelId: Long,
    onFontSizeChange: (Float) -> Unit,
    onToast: (ToastData) -> Unit,
): List<NovelReaderMoreMenuGroup> = buildList {
    add(
        NovelReaderMoreMenuGroup(
            rows = listOf(
                NovelReaderMoreMenuRow(
                    text = strings.novelFontSize,
                    summary = fontSizeSp.toInt().toString() + " sp",
                    enabled = false,
                ),
                NovelReaderMoreMenuRow(
                    text = strings.novelFontSmaller,
                    enabled = fontSizeSp > AppConstants.Novel.MIN_FONT_SIZE_SP,
                    onClick = {
                        onFontSizeChange(
                            (fontSizeSp - 1f).coerceAtLeast(AppConstants.Novel.MIN_FONT_SIZE_SP),
                        )
                    },
                ),
                NovelReaderMoreMenuRow(
                    text = strings.novelFontLarger,
                    enabled = fontSizeSp < AppConstants.Novel.MAX_FONT_SIZE_SP,
                    onClick = {
                        onFontSizeChange(
                            (fontSizeSp + 1f).coerceAtMost(AppConstants.Novel.MAX_FONT_SIZE_SP),
                        )
                    },
                ),
            ),
        ),
    )
    add(
        NovelReaderMoreMenuGroup(
            rows = listOf(
                NovelReaderMoreMenuRow(
                    text = strings.copy,
                    icon = GlassMenuIcons.copy,
                    onClick = {
                        if (!currentText.isNullOrBlank()) {
                            com.perol.pixez.shared.platform.IllustClipboard().copy(currentText)
                            onToast(ToastData(strings.copiedToClipboard, ToastType.Success))
                        }
                    },
                ),
                NovelReaderMoreMenuRow(
                    text = strings.share,
                    icon = GlassMenuIcons.share,
                    onClick = {
                        com.perol.pixez.shared.platform.IllustShare().share(
                            AppConstants.Urls.pixivNovelUrl(novelId),
                            strings.novelReaderTitle,
                        )
                    },
                ),
                NovelReaderMoreMenuRow(
                    text = strings.openInBrowser,
                    icon = GlassMenuIcons.link,
                    onClick = {
                        openSafeUrl(
                            AppConstants.Urls.pixivNovelUrl(novelId),
                            strings,
                            onError = { message -> onToast(ToastData(message, ToastType.Error)) },
                        )
                    },
                ),
            ),
        ),
    )
}
