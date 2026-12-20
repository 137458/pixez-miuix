package com.perol.pixez.shared.ui.coui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CouiActionButtonAccessibilityTest {

    @Test
    fun `action buttons keep a 40dp visual while exposing a 48dp clickable target`() {
        val source = locateSharedSourceFile("ui/coui/component/CouiActionButton.kt").readText()
        val touchTarget = locateSharedSourceFile("ui/utils/AccessibilityExtensions.kt").readText()

        assertTrue(touchTarget.contains("minTouchSize: Dp = 48.dp"), "default accessible touch target must remain 48dp")
        assertAccessibleButton(source, "internal fun CouiActionButton(", "internal fun CouiOverlayActionButton(")
        assertAccessibleButton(source, "internal fun CouiOverlayActionButton(", "internal fun CouiTextAction(")
    }

    @Test
    fun `full screen viewer buttons keep a 40dp visual while exposing a 48dp clickable target`() {
        val source = locateSharedSourceFile("ui/coui/component/CouiFullScreenViewer.kt").readText()
        val button = source.substringAfter("private fun CouiViewerCircleButton(")
            .substringBefore("private fun buildCouiViewerMoreMenuItems(")

        assertTrue(button.contains("accessibleTouchTarget()"), "viewer buttons must use the 48dp default touch target")
        assertTrue(button.contains("size(40.dp)"), "viewer button visual and feedback circle should remain 40dp")
        assertTrue(
            button.indexOf("accessibleTouchTarget()") < button.indexOf(".clickable("),
            "viewer click handling must cover the expanded touch target",
        )
    }

    private fun assertAccessibleButton(source: String, start: String, end: String) {
        val button = source.substringAfter(start).substringBefore(end)
        assertTrue(button.contains("accessibleTouchTarget()"), "$start must use the 48dp default touch target")
        assertTrue(button.contains("size(40.dp)"), "$start must preserve the 40dp visual button")
        assertTrue(
            button.indexOf("accessibleTouchTarget()") < button.indexOf(".clickable("),
            "$start click handling must cover the expanded touch target",
        )
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val candidates = listOf(
                File(dir, suffix),
                File(dir, "shared/$suffix"),
                File(dir, "compose-miuix/shared/$suffix"),
            )
            candidates.firstOrNull(File::isFile)?.let { return it }
            dir = dir.parentFile
        }
        error("Unable to locate $relativePath")
    }
}
