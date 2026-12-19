package com.perol.pixez.shared.ui.coui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import com.perol.pixez.shared.ui.components.PixivAsyncImage

/**
 * COUI 滚动列表图片：禁用逐卡片交叉淡入，避免快速滚动时同屏叠加多张双层合成。
 *
 * 详情页、全屏查看器和带缩略图的渐进式大图仍直接使用 [PixivAsyncImage]，保持它们的入场过渡。
 */
@Composable
internal fun CouiListImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    thumbnailUrl: Any? = null,
    filterQuality: FilterQuality = DrawScope.DefaultFilterQuality,
) {
    PixivAsyncImage(
        model = model,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        thumbnailUrl = thumbnailUrl,
        crossfadeMillis = 0,
        filterQuality = filterQuality,
    )
}
