package com.perol.pixez.shared.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.mirrorInRtl
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶栏主体内容行：返回按钮 + 动态标题 + 右侧操作组。
 *
 * @param collapseProgressProvider 作品折叠进度（0f 展开，1f 完全折叠）
 * @param illust 作品数据，为 null 时隐藏标题与部分操作
 */
@Composable
internal fun IllustDetailTopBarHeader(
    collapseProgressProvider: () -> Float,
    illust: Illust?,
    detailBackdrop: Backdrop?,
    isBookmarked: Boolean,
    isBookmarkLoading: Boolean,
    bookmarkHeartScale: Animatable<Float, AnimationVector1D>,
    onBookmarkClick: () -> Unit,
    isDownloading: Boolean,
    onDownloadClick: () -> Unit,
    onBack: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreBounds: (Rect) -> Unit = {},
) {
    val strings = LocalStrings.current
    val collapseProgress = collapseProgressProvider()
    val bubbleAlpha = (1f - collapseProgress * 2f).coerceIn(0f, 1f)
    val dynamicIconTint = lerp(Color.White, MiuixTheme.colorScheme.onSurface, collapseProgress)

    GlassTopAppBar(
        title = illust?.title.orEmpty(),
        modifier = modifier,
        expandable = false,
        backdrop = detailBackdrop,
        progressiveBlur = detailBackdrop != null,
        // 作品图片的折叠进度直接控制背景淡入，避免叠加顶栏自身的滚动动画。
        isContentScrolled = true,
        backgroundAlpha = collapseProgressProvider,
        titleAlpha = { ((collapseProgressProvider() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
        navigationIcon = {
            LiquidCircleActionButton(
                tooltip = strings.back,
                onClick = onBack,
                bubbleAlpha = bubbleAlpha,
                detailBackdrop = detailBackdrop,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                    contentDescription = strings.back,
                    tint = dynamicIconTint,
                    modifier = Modifier.size(22.dp).mirrorInRtl(),
                )
            }
        },
        actions = {
            IllustDetailTopBarActions(
                illust = illust,
                collapseProgress = collapseProgress,
                dynamicIconTint = dynamicIconTint,
                bubbleAlpha = bubbleAlpha,
                detailBackdrop = detailBackdrop,
                isBookmarked = isBookmarked,
                isBookmarkLoading = isBookmarkLoading,
                bookmarkHeartScale = bookmarkHeartScale,
                onBookmarkClick = onBookmarkClick,
                isDownloading = isDownloading,
                onDownloadClick = onDownloadClick,
                onMoreClick = onMoreClick,
                onMoreBounds = onMoreBounds,
            )
        },
    )
}

/**
 * 右侧操作按钮组：收藏、下载、更多菜单。
 */
@Composable
internal fun IllustDetailTopBarActions(
    illust: Illust?,
    collapseProgress: Float,
    dynamicIconTint: Color,
    bubbleAlpha: Float,
    detailBackdrop: Backdrop?,
    isBookmarked: Boolean,
    isBookmarkLoading: Boolean,
    bookmarkHeartScale: Animatable<Float, AnimationVector1D>,
    onBookmarkClick: () -> Unit,
    isDownloading: Boolean,
    onDownloadClick: () -> Unit,
    onMoreClick: () -> Unit,
    onMoreBounds: (Rect) -> Unit = {},
) {
    val strings = LocalStrings.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 1. 收藏按钮
        LiquidCircleActionButton(
            tooltip = if (isBookmarked) strings.bookmarked else strings.bookmark,
            onClick = onBookmarkClick,
            bubbleAlpha = bubbleAlpha,
            detailBackdrop = detailBackdrop,
            enabled = !isBookmarkLoading && illust != null,
        ) {
            Icon(
                painter = rememberSymbolPainter(if (isBookmarked) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites),
                contentDescription = if (isBookmarked) strings.bookmarked else strings.bookmark,
                tint = if (isBookmarked) LocalAppExtraColors.current.bookmarkActive else dynamicIconTint,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = bookmarkHeartScale.value
                        scaleY = bookmarkHeartScale.value
                    },
            )
        }

        // 2. 下载按钮
        LiquidCircleActionButton(
            tooltip = strings.download,
            onClick = onDownloadClick,
            bubbleAlpha = bubbleAlpha,
            detailBackdrop = detailBackdrop,
            enabled = !isDownloading && illust != null,
        ) {
            if (isDownloading) {
                InfiniteProgressIndicator(
                    color = if (collapseProgress > 0.5f) MiuixTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                    contentDescription = strings.download,
                    tint = dynamicIconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // 3. 更多菜单按钮
        if (illust != null) {
            LiquidCircleActionButton(
                tooltip = strings.menuMoreActions,
                onClick = onMoreClick,
                bubbleAlpha = bubbleAlpha,
                detailBackdrop = detailBackdrop,
                // 玻璃菜单以按钮的窗口边界为展开起点，由按钮布局时回填给顶栏。
                modifier = Modifier.onGloballyPositioned { onMoreBounds(it.boundsInWindow()) },
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                    contentDescription = strings.menuMoreActions,
                    tint = dynamicIconTint,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
