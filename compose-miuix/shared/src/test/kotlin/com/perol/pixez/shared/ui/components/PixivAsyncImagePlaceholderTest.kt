package com.perol.pixez.shared.ui.components

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import coil3.compose.AsyncImagePainter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 验证加载中间状态的占位画家替换规则：
 * 携带 null 画家的 Loading/Error 会让整个节点什么都不绘制（表现为详情页灰底），
 * 必须由本替换函数兜底；Empty 是请求启动前的初始态，仅在防御性场景流经替换函数。
 */
class PixivAsyncImagePlaceholderTest {

    private class FakePainter(
        override val intrinsicSize: Size = Size(100f, 100f),
    ) : Painter() {
        override fun DrawScope.onDraw() {}
    }

    @Test
    fun emptyStateFallsBackToLoadingWithPlaceholder() {
        val placeholder = FakePainter()

        val result = substitutePixivImagePlaceholder(AsyncImagePainter.State.Empty, placeholder)

        assertTrue(result is AsyncImagePainter.State.Loading, "Empty 应映射为 Loading 以进入绘制树")
        assertSame(placeholder, result.painter, "Loading 态必须携带占位画家")
    }

    @Test
    fun loadingWithNullPainterGetsPlaceholder() {
        val placeholder = FakePainter()

        val result = substitutePixivImagePlaceholder(AsyncImagePainter.State.Loading(null), placeholder)

        assertTrue(result is AsyncImagePainter.State.Loading)
        assertSame(placeholder, result.painter)
    }

    @Test
    fun loadingWithExistingPainterIsUntouched() {
        val existing = FakePainter()
        val placeholder = FakePainter()
        val state = AsyncImagePainter.State.Loading(existing)

        val result = substitutePixivImagePlaceholder(state, placeholder)

        assertSame(state, result, "已有画家的 Loading 不应被占位画家覆盖")
        assertSame(existing, result.painter)
    }

    @Test
    fun nullPlaceholderKeepsStateUntouched() {
        val state = AsyncImagePainter.State.Empty

        val result = substitutePixivImagePlaceholder(state, placeholder = null)

        assertSame(state, result)
    }

    @Test
    fun emptyWithoutPlaceholderYieldsNullPainter() {
        val result = substitutePixivImagePlaceholder(AsyncImagePainter.State.Empty, placeholder = null)

        assertFalse(
            result is AsyncImagePainter.State.Loading && result.painter != null,
            "无占位画家时不应伪造携带画家的状态",
        )
    }

    @Test
    fun unspecifiedIntrinsicSizePlaceholderIsNotInjectedToPreventCrossfadeSizePoisoning() {
        val unreadyPlaceholder = FakePainter(intrinsicSize = Size.Unspecified)
        val loadingState = AsyncImagePainter.State.Loading(null)

        val result = substitutePixivImagePlaceholder(loadingState, unreadyPlaceholder)

        assertSame(
            loadingState,
            result,
            "intrinsicSize 为 Unspecified 的未就绪占位画家严禁注入，否则 CrossfadePainter.intrinsicSize 会永久退化为 Unspecified",
        )
    }

    @Test
    fun sameUrlOriginalSizeReusesStandardCacheAsThumbnailPlaceholder() {
        val url = "https://i.pximg.net/img-master/img/2026/01/01/12345_p0_master1200.jpg"
        assertTrue(
            shouldUsePixivThumbnailPlaceholder(
                transformedModel = url,
                transformedThumbnailCacheKey = url,
                loadOriginalSize = true,
            ),
            "原图解码使用独立 #original 内存缓存键，同 URL 也应复用标准缓存做首帧占位",
        )
        assertFalse(
            shouldUsePixivThumbnailPlaceholder(
                transformedModel = url,
                transformedThumbnailCacheKey = url,
                loadOriginalSize = false,
            ),
            "非原图模式同 URL 共享同一内存缓存键，无需重复缩略图占位",
        )
        assertFalse(
            shouldUsePixivThumbnailPlaceholder(
                transformedModel = url,
                transformedThumbnailCacheKey = "   ",
                loadOriginalSize = true,
            ),
            "空白缩略图键不得启用占位",
        )
    }
}
