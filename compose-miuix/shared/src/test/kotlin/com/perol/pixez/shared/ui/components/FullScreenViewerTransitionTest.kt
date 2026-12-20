package com.perol.pixez.shared.ui.components

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Rect
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FullScreenViewerTransitionTest {

    @Test
    fun `MIUIX viewer backdrop does not bake in a black rectangle`() {
        val suffix = "src/main/kotlin/com/perol/pixez/shared/ui/components/IllustFullScreenViewer.kt"
        val viewerSource = generateSequence(File("").absoluteFile) { it.parentFile }
            .flatMap { dir ->
                sequenceOf(File(dir, suffix), File(dir, "shared/$suffix"), File(dir, "compose-miuix/shared/$suffix"))
            }
            .first { it.isFile }
            .readText()
        val opaqueCapture = Regex("""rememberLayerBackdrop\(\s*backgroundColor\s*=\s*Color\.Black""")
            .find(viewerSource)
        assertNull(opaqueCapture?.value, "Viewer black must come from the fading scrim")
    }

    @Test
    fun `MIUIX viewer backdrop capture stays outside artwork transform`() {
        val suffix = "src/main/kotlin/com/perol/pixez/shared/ui/components/IllustFullScreenViewer.kt"
        val viewerSource = generateSequence(File("").absoluteFile) { it.parentFile }
            .flatMap { dir ->
                sequenceOf(File(dir, suffix), File(dir, "shared/$suffix"), File(dir, "compose-miuix/shared/$suffix"))
            }
            .first { it.isFile }
            .readText()
        val fixedViewerLayer = Regex(
            """Box\(\s*modifier = Modifier\s*\.fillMaxSize\(\)\s*\.blurBackdropSource\(internalBackdrop\)\s*\.fullScreenViewerScrim\(transitionState\)\s*,\s*\)\s*\{\s*ViewerPagesSection""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        assertTrue(
            fixedViewerLayer.containsMatchIn(viewerSource),
            "Backdrop and scrim must belong to the fixed viewer layer",
        )
    }

    @Test
    fun `DetailImageBoundsTracker 过滤视口外卡片并返回可见页矩形`() {
        val tracker = DetailImageBoundsTracker()
        tracker.viewportBounds = Rect(0f, 0f, 1080f, 2400f)

        val page0 = Rect(0f, 120f, 1080f, 1200f)
        val offscreen = Rect(0f, -1500f, 1080f, -100f)
        tracker.updatePageBounds(0, page0)
        tracker.updatePageBounds(1, offscreen)

        assertEquals(page0, tracker.visibleBoundsFor(0))
        assertNull(tracker.visibleBoundsFor(1))

        tracker.removePageBounds(0)
        assertNull(tracker.visibleBoundsFor(0))
    }

    @Test
    fun `resolveViewerDismissOutcome 按纵向位移与释放速度判定提交或取消`() {
        assertEquals(
            ViewerDismissOutcome.COMMIT,
            resolveViewerDismissOutcome(dragOffsetY = 280f, velocityY = 0f, containerHeightPx = 2000f),
        )
        assertEquals(
            ViewerDismissOutcome.COMMIT,
            resolveViewerDismissOutcome(dragOffsetY = 60f, velocityY = 1150f, containerHeightPx = 2000f),
        )
        assertEquals(
            ViewerDismissOutcome.COMMIT,
            resolveViewerDismissOutcome(dragOffsetY = -450f, velocityY = 0f, containerHeightPx = 2000f),
        )
        assertEquals(
            ViewerDismissOutcome.CANCEL,
            resolveViewerDismissOutcome(dragOffsetY = 120f, velocityY = 200f, containerHeightPx = 2000f),
        )
        assertEquals(
            ViewerDismissOutcome.CANCEL,
            resolveViewerDismissOutcome(dragOffsetY = 60f, velocityY = -2200f, containerHeightPx = 2000f),
            "向下位移后反向上滑释放不得按速度关闭查看器",
        )
        assertEquals(
            ViewerDismissOutcome.CANCEL,
            resolveViewerDismissOutcome(dragOffsetY = -60f, velocityY = 2200f, containerHeightPx = 2000f),
            "向上位移后反向下滑释放不得按速度关闭查看器",
        )
        assertEquals(
            ViewerDismissOutcome.COMMIT,
            resolveViewerDismissOutcome(dragOffsetY = -60f, velocityY = -2200f, containerHeightPx = 2000f),
            "快速向上拖拽仍应支持关闭查看器",
        )
    }

    @Test
    fun `resolveViewerOriginEndpoint 精确将居中大图映射到原图位置与缩放`() {
        val container = Rect(0f, 0f, 1000f, 2000f)
        val origin = Rect(100f, 200f, 900f, 1000f) // 800x800, center=(500,600)
        val endpoint = resolveViewerOriginEndpoint(
            originRect = origin,
            containerBounds = container,
            imageAspectRatio = 1f,
        )
        // 1:1 图片在 1000x2000 中 ContentScale.Fit 后宽度为 1000，缩放比为 800 / 1000 = 0.8
        assertEquals(0f, endpoint.translationX, 1e-3f)
        assertEquals(-400f, endpoint.translationY, 1e-3f)
        assertEquals(0.8f, endpoint.scale, 1e-3f)
        assertEquals(0f, endpoint.backgroundAlpha, 1e-3f)
    }

    @Test
    fun `lerpViewerTransform 线性插值起止态`() {
        val start = FullScreenViewerTransform(
            translationX = 100f,
            translationY = -200f,
            scale = 0.6f,
            cornerRadiusPx = 20f,
            backgroundAlpha = 0f,
            contentAlpha = 0.5f,
            controlsAlpha = 0f,
        )
        val end = FullScreenViewerTransform()
        val mid = lerpViewerTransform(start, end, 0.5f)
        assertEquals(50f, mid.translationX, 1e-3f)
        assertEquals(-100f, mid.translationY, 1e-3f)
        assertEquals(0.8f, mid.scale, 1e-3f)
        assertEquals(10f, mid.cornerRadiusPx, 1e-3f)
        assertEquals(0.5f, mid.backgroundAlpha, 1e-3f)
        assertEquals(0.75f, mid.contentAlpha, 1e-3f)
        assertEquals(0.5f, mid.controlsAlpha, 1e-3f)
    }

    @Test
    fun `startOpenIfReady 仅首次返回 true 避免旋屏重播且 requestDismiss 取消仍回调关闭`() = runBlocking {
        var dismissedCount = 0
        val state = FullScreenViewerTransitionState(
            initialPage = 0,
            imageAspectRatio = 1f,
            originBoundsProvider = { null },
            onDismissComplete = { dismissedCount++ },
        )
        state.containerBounds = Rect(0f, 0f, 1080f, 2400f)
        assertTrue(state.startOpenIfReady())
        state.containerBounds = Rect(0f, 0f, 2400f, 1080f)
        assertFalse(state.startOpenIfReady(), "旋屏改变容器尺寸后不得重播开屏动画")

        val clock = BroadcastFrameClock()
        val job = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            state.requestDismiss()
        }
        job.cancel(CancellationException("test cancel"))
        job.join()
        assertEquals(1, dismissedCount, "关闭协程被取消时也应通过 finally 完成回调")
    }

    @Test
    fun `DetailImageBoundsTracker 按归属令牌管理隐藏页防止旧看图器误清`() {
        val tracker = DetailImageBoundsTracker()
        val firstOwner = Any()
        val secondOwner = Any()

        assertNull(tracker.hiddenPageIndex)
        tracker.setHiddenPage(firstOwner, 0)
        assertEquals(0, tracker.hiddenPageIndex)

        tracker.setHiddenPage(secondOwner, 2)
        assertEquals(2, tracker.hiddenPageIndex)

        // 旧看图器释放时不得清除新看图器持有的隐藏状态
        tracker.clearHiddenPage(firstOwner)
        assertEquals(2, tracker.hiddenPageIndex)

        tracker.clearHiddenPage(secondOwner)
        assertNull(tracker.hiddenPageIndex)
    }

    @Test
    fun `FullScreenViewerTransitionState 在有锚点打开拖拽和回落期间隐藏源页并在无锚点时保持可见`() = runBlocking {
        val visibleBounds = mapOf(
            0 to Rect(0f, 120f, 1080f, 1200f),
            2 to Rect(0f, 200f, 1080f, 1400f),
        )
        val state = FullScreenViewerTransitionState(
            initialPage = 0,
            imageAspectRatio = 1f,
            originBoundsProvider = { page -> visibleBounds[page] },
            onDismissComplete = {},
        )
        state.containerBounds = Rect(0f, 0f, 1080f, 2400f)

        // 首帧未启动前 contentAlpha == 0，不得提前隐藏源图造成白洞
        assertNull(state.hiddenOriginPage())

        // 有锚点打开立即隐藏初始源页
        assertTrue(state.startOpenIfReady())
        assertEquals(0, state.hiddenOriginPage())

        // 翻到另一个可见页后，隐藏目标同步切换，下拉拖拽仍隐藏该页
        state.currentPage = 2
        assertEquals(2, state.hiddenOriginPage())
        state.updateDrag(androidx.compose.ui.geometry.Offset(0f, 180f))
        assertEquals(2, state.hiddenOriginPage())

        // 翻到视口外不可见页后，关闭走无锚点淡出，不隐藏任何底图
        state.currentPage = 1
        assertNull(state.hiddenOriginPage())

        val clock = BroadcastFrameClock()
        val dismissInvisible = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            state.requestDismiss()
        }
        assertNull(state.hiddenOriginPage())
        dismissInvisible.cancel()
        dismissInvisible.join()

        // 回到可见页执行有锚点关闭时，应全程锁定隐藏该落点页
        val anchoredState = FullScreenViewerTransitionState(
            initialPage = 0,
            imageAspectRatio = 1f,
            originBoundsProvider = { page -> visibleBounds[page] },
            onDismissComplete = {},
        )
        anchoredState.containerBounds = Rect(0f, 0f, 1080f, 2400f)
        assertTrue(anchoredState.startOpenIfReady())
        anchoredState.currentPage = 2
        val dismissAnchored = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            anchoredState.requestDismiss()
        }
        assertEquals(2, anchoredState.hiddenOriginPage())
        dismissAnchored.cancel()
        dismissAnchored.join()

        // 无锚点打开时不隐藏底图
        val unanchoredState = FullScreenViewerTransitionState(
            initialPage = 0,
            imageAspectRatio = 1f,
            originBoundsProvider = { null },
            onDismissComplete = {},
        )
        unanchoredState.containerBounds = Rect(0f, 0f, 1080f, 2400f)
        assertTrue(unanchoredState.startOpenIfReady())
        assertNull(unanchoredState.hiddenOriginPage())
    }

    @Test
    fun `FullScreenViewerTransitionState 多页非首页在 provider 返回 null 时使用自身锚点比例而非首页比例`() {
        val narrowOrigin = Rect(200f, 800f, 800f, 1100f) // 600x300 (2:1)
        val narrowState = FullScreenViewerTransitionState(
            initialPage = 1,
            imageAspectRatio = 0.25f, // 若错用首页 0.25f，在 1000x2000 中 fittedWidth = 500 -> scale = 1.2
            imageAspectRatioProvider = { page -> if (page == 0) 0.25f else null },
            originBoundsProvider = { page -> if (page == 1) narrowOrigin else null },
            onDismissComplete = {},
        )
        narrowState.containerBounds = Rect(0f, 0f, 1000f, 2000f)
        assertTrue(narrowState.startOpenIfReady())
        // 正确使用 2:1 自身比例：fittedWidth = 1000 -> scale = 600 / 1000 = 0.6
        assertEquals(0.6f, narrowState.currentTransform().scale, 1e-3f)
    }
}
