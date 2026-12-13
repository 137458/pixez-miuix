package com.perol.pixez.shared.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.perol.pixez.shared.ui.coui.component.couiConicProgressBarEnabled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerZoomAndUgoiraProgressTest {

    @Test
    fun `ViewerZoomBounce stays within ZoomState Bounce invariants`() {
        assertTrue(ViewerZoomBounce.lower > 0f && ViewerZoomBounce.lower < 1f)
        assertTrue(ViewerZoomBounce.upper > 1f)
    }

    @Test
    fun `resolveViewerZoomActive blocks drag-dismiss when zoomed in or bouncing below 1x`() {
        assertFalse(resolveViewerZoomActive(1.0f))
        assertFalse(resolveViewerZoomActive(1.02f))
        assertFalse(resolveViewerZoomActive(0.98f))
        assertTrue(resolveViewerZoomActive(1.05f))
        assertTrue(resolveViewerZoomActive(2.5f))
        assertTrue(resolveViewerZoomActive(0.90f))
    }

    @Test
    fun `resolveViewerLongPressAnchorBounds builds unit rect at window offset and handles unspecified`() {
        assertEquals(
            Rect(120f, 340f, 121f, 341f),
            resolveViewerLongPressAnchorBounds(Offset(120f, 340f)),
        )
        assertEquals(
            Rect.Zero,
            resolveViewerLongPressAnchorBounds(Offset.Unspecified),
        )
    }

    @Test
    fun `resolveUgoiraDownloadProgress computes clamped fraction only when content length is positive`() {
        assertNull(resolveUgoiraDownloadProgress(bytesRead = 100L, totalBytes = null))
        assertNull(resolveUgoiraDownloadProgress(bytesRead = 100L, totalBytes = 0L))
        assertNull(resolveUgoiraDownloadProgress(bytesRead = 100L, totalBytes = -1L))
        assertNull(resolveUgoiraDownloadProgress(bytesRead = -5L, totalBytes = 100L))
        assertEquals(0f, resolveUgoiraDownloadProgress(bytesRead = 0L, totalBytes = 1000L)!!, 1e-5f)
        assertEquals(0.45f, resolveUgoiraDownloadProgress(bytesRead = 450L, totalBytes = 1000L)!!, 1e-5f)
        assertEquals(1f, resolveUgoiraDownloadProgress(bytesRead = 1200L, totalBytes = 1000L)!!, 1e-5f)
    }

    @Test
    fun `resolveUgoiraExtractProgress computes clamped fraction only when total frames is positive`() {
        assertNull(resolveUgoiraExtractProgress(extractedCount = 1, totalFrames = 0))
        assertNull(resolveUgoiraExtractProgress(extractedCount = 1, totalFrames = -3))
        assertNull(resolveUgoiraExtractProgress(extractedCount = -1, totalFrames = 10))
        assertEquals(0f, resolveUgoiraExtractProgress(extractedCount = 0, totalFrames = 10)!!, 1e-5f)
        assertEquals(0.5f, resolveUgoiraExtractProgress(extractedCount = 5, totalFrames = 10)!!, 1e-5f)
        assertEquals(1f, resolveUgoiraExtractProgress(extractedCount = 12, totalFrames = 10)!!, 1e-5f)
    }

    @Test
    fun `resolveUgoiraOverallProgress maps download to 0_75 and extract to 0_75_1_0 monotonically`() {
        assertNull(resolveUgoiraOverallProgress(UgoiraLoadStage.LoadingMetadata, 0.5f))
        assertNull(resolveUgoiraOverallProgress(UgoiraLoadStage.Downloading, null))
        assertNull(resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, null))

        assertEquals(0f, resolveUgoiraOverallProgress(UgoiraLoadStage.Downloading, 0f)!!, 1e-5f)
        assertEquals(0.375f, resolveUgoiraOverallProgress(UgoiraLoadStage.Downloading, 0.5f)!!, 1e-5f)
        assertEquals(0.75f, resolveUgoiraOverallProgress(UgoiraLoadStage.Downloading, 1f)!!, 1e-5f)
        assertEquals(0.75f, resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, 0f)!!, 1e-5f)
        assertEquals(0.875f, resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, 0.5f)!!, 1e-5f)
        assertEquals(1f, resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, 1f)!!, 1e-5f)
    }

    @Test
    fun `formatUgoiraLoadingLabel appends integer percentage only for finite determinate progress`() {
        assertEquals("Downloading", formatUgoiraLoadingLabel("Downloading", null))
        assertEquals("Downloading", formatUgoiraLoadingLabel("Downloading", Float.NaN))
        assertEquals("Downloading 0%", formatUgoiraLoadingLabel("Downloading", -0.2f))
        assertEquals("Downloading 45%", formatUgoiraLoadingLabel("Downloading", 0.454f))
        assertEquals("Extracting 100%", formatUgoiraLoadingLabel("Extracting", 1.2f))
    }

    @Test
    fun `couiConicProgressBarEnabled requires API 33 plus and finite determinate progress`() {
        assertFalse(couiConicProgressBarEnabled(sdkInt = 31, progress = 0.5f))
        assertFalse(couiConicProgressBarEnabled(sdkInt = 32, progress = 0.5f))
        assertFalse(couiConicProgressBarEnabled(sdkInt = 33, progress = null))
        assertFalse(couiConicProgressBarEnabled(sdkInt = 34, progress = Float.NaN))
        assertTrue(couiConicProgressBarEnabled(sdkInt = 33, progress = 0f))
        assertTrue(couiConicProgressBarEnabled(sdkInt = 35, progress = 0.75f))
    }
}
