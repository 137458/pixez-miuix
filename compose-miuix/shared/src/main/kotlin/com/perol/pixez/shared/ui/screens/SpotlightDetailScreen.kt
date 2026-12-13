package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.navigation.animation.illustTransitionBounds

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.AmWork
import com.perol.pixez.shared.data.model.SpotlightArticle
import com.perol.pixez.shared.data.model.SpotlightDetail
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalPixivisionRepository
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.runClipboardShare
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * Pixivision Spotlight 原生特辑阅读详情页。
 * 采用 MIUIX 标准 TopAppBar 与可折叠滑动标题栏，
 * 支持普通插画特辑与大合辑（Feature Collection）嵌套浏览。
 */
@Composable
fun SpotlightDetailScreen(
    article: SpotlightArticle,
    onBack: () -> Unit,
    onIllustClick: (Long) -> Unit,
    onUserClick: (Long) -> Unit,
    onArticleClick: (SpotlightArticle) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val repository = LocalPixivisionRepository.current
    val strings = LocalStrings.current
    var retryKey by rememberSaveable { mutableIntStateOf(0) }
    var isManualRefreshing by rememberSaveable { mutableStateOf(false) }
    val toastSink = LocalToastSink.current
    val showErrorToast: (String) -> Unit = { toastSink(ToastData(it, ToastType.Error)) }

    // 使用已有的内存缓存初始化，避免从画作详情返回时触发页面闪烁与重新请求
    val state = produceState<Result<SpotlightDetail>?>(
        initialValue = repository.getCachedSpotlightDetail(article.articleUrl)?.let { Result.success(it) },
        article.articleUrl,
        retryKey,
    ) {
        val result = suspendRunCatchingNonCancel {
            repository.getSpotlightArticleDetail(article.articleUrl, forceRefresh = isManualRefreshing)
        }
        isManualRefreshing = false
        value = result
    }

    val triggerManualRefresh: () -> Unit = {
        isManualRefreshing = true
        retryKey++
    }

    val effectiveColumns = rememberSpotlightGridColumns()
    val clipboard = remember { com.perol.pixez.shared.platform.IllustClipboard() }
    val share = remember { com.perol.pixez.shared.platform.IllustShare() }

    // toastSink 是闭包捕获的宿主回调，身份变化后旧闭包会继续向失效宿主投递，故一并入键。
    val moreMenuRows = remember(article, strings, toastSink) {
        listOf(
            SpotlightMoreMenuRow(
                text = strings.menuCopyLink,
                onClick = {
                    runClipboardShare(
                        success = ToastData(strings.copiedToClipboard, ToastType.Success),
                        failurePrefix = "${strings.copy}${strings.failedSuffix}",
                        onToast = toastSink,
                    ) { clipboard.copy(article.articleUrl) }
                        .onFailure { Napier.w("复制文章链接失败", it) }
                },
            ),
            SpotlightMoreMenuRow(
                text = strings.share,
                onClick = {
                    runClipboardShare(
                        success = ToastData(strings.share, ToastType.Success),
                        failurePrefix = "${strings.share}${strings.failedSuffix}",
                        onToast = toastSink,
                    ) { share.share(article.articleUrl, article.pureTitle.ifBlank { article.title }) }
                        .onFailure { Napier.w("分享文章链接失败", it) }
                },
            ),
            SpotlightMoreMenuRow(
                text = strings.openInBrowser,
                onClick = { openSafeUrl(article.articleUrl, strings, onError = showErrorToast) },
            ),
        )
    }

    var showMoreMenu by rememberSaveable { mutableStateOf(false) }
    // 「更多」按钮在窗口坐标下的边界：玻璃弹层以此为展开起点。
    var moreAnchorBounds by remember { mutableStateOf(Rect.Zero) }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    // 玻璃弹层需要与页面同尺寸的宿主（整页点外关闭、按窗口坐标定位）。
    Box(modifier = modifier.fillMaxSize()) {
    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = article.pureTitle.ifBlank { article.title },
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        actions = {
            top.yukonga.miuix.kmp.basic.TooltipBox(text = strings.refresh) {
                GlassIconButton(onClick = triggerManualRefresh) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                        contentDescription = strings.refresh,
                    )
                }
            }
            top.yukonga.miuix.kmp.basic.TooltipBox(text = strings.menuMoreActions) {
                GlassIconButton(
                    onClick = { showMoreMenu = !showMoreMenu },
                    modifier = Modifier.onGloballyPositioned { moreAnchorBounds = it.boundsInWindow() },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                        contentDescription = strings.menuMoreActions,
                    )
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
        ) {
            val result = state.value
            when {
                result == null -> LoadingPlaceholder(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                )

                result.isSuccess -> {
                    val detail = result.getOrNull() ?: SpotlightDetail(
                        title = article.title,
                        pureTitle = article.pureTitle,
                        coverUrl = article.thumbnail,
                        rawUrl = article.articleUrl,
                    )

                    PullToRefresh(
                        isRefreshing = isManualRefreshing,
                        onRefresh = triggerManualRefresh,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = paddingValues.calculateTopPadding()),
                        topAppBarScrollBehavior = scrollBehavior,
                    ) {
                        LazyVerticalStaggeredGrid(
                            columns = effectiveColumns,
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(scrollBehavior.nestedScrollConnection),
                            contentPadding = PaddingValues(
                                top = paddingValues.calculateTopPadding() + 12.dp,
                                bottom = 48.dp,
                            ),
                            verticalItemSpacing = 12.dp,
                        ) {
                        // 顶部文章封面与标题
                        item(span = StaggeredGridItemSpan.FullLine) {
                            ArticleHeaderCard(
                                article = article,
                                detail = detail,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }

                        // 导语简介
                        if (detail.description.isNotBlank()) {
                            item(span = StaggeredGridItemSpan.FullLine) {
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                    ) {
                                        Text(
                                            text = strings.spotlightLead,
                                            style = MiuixTheme.textStyles.title4,
                                            fontWeight = FontWeight.Bold,
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = detail.description,
                                            style = MiuixTheme.textStyles.body1,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        // 特辑合集（子特辑列表）
                        if (detail.subArticles.isNotEmpty()) {
                            item(span = StaggeredGridItemSpan.FullLine) {
                                SmallTitle(
                                    text = "${strings.includedArticles} (${detail.subArticles.size})",
                                )
                            }

                            items(
                                items = detail.subArticles,
                                key = { "sub_${it.id}" },
                            ) { subArticle ->
                                SpotlightArticleCard(
                                    article = subArticle,
                                    onClick = { onArticleClick(subArticle) },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                        }

                        // 收录画作分区列表
                        if (detail.works.isNotEmpty()) {
                            item(span = StaggeredGridItemSpan.FullLine) {
                                SmallTitle(
                                    text = "${strings.includedWorks} (${detail.works.size})",
                                )
                            }

                            // 作品瀑布流卡片列表
                            items(
                                items = detail.works,
                                key = { it.arworkLink ?: it.showImage.orEmpty() },
                            ) { work ->
                                SpotlightWorkCard(
                                    work = work,
                                    onIllustClick = {
                                        work.illustId?.let(onIllustClick)
                                    },
                                    onUserClick = {
                                        work.userId?.let(onUserClick)
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                        }

                        // 底部在浏览器查看原文卡片
                        item(span = StaggeredGridItemSpan.FullLine) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .clickable { openSafeUrl(article.articleUrl, strings, onError = showErrorToast) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = strings.viewOriginalArticle,
                                            style = MiuixTheme.textStyles.headline2,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = article.articleUrl,
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                        contentDescription = strings.openInBrowser,
                                        tint = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    ErrorPlaceholder(
                        error = result.exceptionOrNull(),
                        onRetry = triggerManualRefresh,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    Button(
                        onClick = { openSafeUrl(article.articleUrl, strings, onError = showErrorToast) },
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Text(strings.viewOriginalArticle)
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
        moreMenuRows.forEach { row ->
            GlassPopupItem(
                text = row.text,
                onClick = {
                    showMoreMenu = false
                    row.onClick()
                },
            )
        }
    }
    }
}

/**
 * 特辑更多菜单的单行条目。
 */
private class SpotlightMoreMenuRow(
    val text: String,
    val onClick: () -> Unit,
)

/**
 * 特辑顶部封面大图与标题卡片。
 */
@Composable
private fun ArticleHeaderCard(
    article: SpotlightArticle,
    detail: SpotlightDetail,
    modifier: Modifier = Modifier,
) {
    val coverUrl = detail.coverUrl ?: article.thumbnail

    Card(
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                PixivAsyncImage(
                    model = coverUrl,
                    contentDescription = article.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    text = article.pureTitle.ifBlank { detail.pureTitle.ifBlank { article.title } },
                    style = MiuixTheme.textStyles.title2,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )

                if (article.publishDate.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = article.publishDate.take(10),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 特辑收录的单个画作与画师卡片：直接点击卡片/图片进入作品详情，点击画师行进入画师主页。
 */
@Composable
private fun SpotlightWorkCard(
    work: AmWork,
    onIllustClick: () -> Unit,
    onUserClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .illustTransitionBounds(
                illustId = work.illustId,
                cornerRadius = AppConstants.Layout.ILLUST_CARD_CORNER_RADIUS_DP.dp,
            )
            .clickable(enabled = work.illustId != null, onClick = onIllustClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 画师信息栏（点击可直接前往画师个人主页）
            if (work.user != null || work.userImage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = work.userId != null, onClick = onUserClick)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (work.userImage != null) {
                        PixivAsyncImage(
                            model = work.userImage,
                            contentDescription = work.user,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = work.user ?: strings.author,
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (work.userId != null) {
                        Text(
                            text = "›",
                            style = MiuixTheme.textStyles.headline2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            // 画作大图 / 预览图
            if (work.showImage != null) {
                PixivAsyncImage(
                    model = work.showImage,
                    contentDescription = work.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    contentScale = ContentScale.Crop,
                )
            }

            // 画作标题与插画 ID 说明
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!work.title.isNullOrBlank()) {
                    Text(
                        text = work.title,
                        style = MiuixTheme.textStyles.headline2,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (work.illustId != null) {
                    Text(
                        text = "ID: ${work.illustId}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}
