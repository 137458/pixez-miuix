package com.perol.pixez.shared.ui.navigation

import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertTrue

/** Guards the shared PagerState wiring required for continuous COUI navigation feedback. */
class MainPagerNavigationWiringTest {

    private fun readUi(relativePath: String): String {
        var directory: Path? = Path.of(System.getProperty("user.dir")).toAbsolutePath()
        while (directory != null) {
            val sharedSource = directory.resolve("shared/src/main/kotlin/com/perol/pixez/shared/ui")
            if (sharedSource.isDirectory()) {
                val file = sharedSource.resolve(relativePath)
                check(file.exists()) { "Missing source file: $file" }
                return file.readText()
            }
            directory = directory.parent
        }
        error("Could not locate shared UI sources from ${System.getProperty("user.dir")}")
    }

    @Test
    fun `main pager state is shared with page content and skin navigation`() {
        val screens = readUi("navigation/RootChildScreens.kt")
        val root = readUi("navigation/RootContent.kt")
        val skinContract = readUi("skin/SkinPages.kt")

        assertTrue(
            screens.contains("pagerState: PagerState"),
            "MainContent must receive its PagerState from the main-page host",
        )
        assertTrue(
            Regex("""HorizontalPager\(\s+state = pagerState,""").containsMatchIn(screens),
            "The displayed pages must use the state shared with navigation chrome",
        )
        assertTrue(
            root.contains("pagerState = pagerState") && root.contains("skinPages.navigationBar("),
            "The main-page host must pass its PagerState to both page content and skin navigation",
        )
        assertTrue(
            skinContract.contains("pagerState: PagerState"),
            "The skin navigation contract must carry PagerState",
        )
    }

    @Test
    fun `main pager uses the complete MIUIX cross axis gesture contract`() {
        val screens = readUi("navigation/RootChildScreens.kt")

        assertTrue(
            screens.contains(".pagerGestureOverride(") &&
                screens.contains("flingBehavior = pagerFlingBehavior"),
            "MIUIX cross-axis gesture takeover must be attached to the Foundation HorizontalPager",
        )
        assertTrue(
            screens.contains("userScrollEnabled = isCouiSkin") &&
                screens.contains("flingBehavior = pagerFlingBehavior") &&
                screens.contains("pageNestedScrollConnection = pagerNestedScrollConnection"),
            "the custom recognizer must replace native input while preserving the shared fling and child vertical motion",
        )
        assertTrue(
            screens.contains("PagerDefaults.flingBehavior(") &&
                screens.contains("snapAnimationSpec = PagerNavigationSpringSpec"),
            "tab snapping and gesture takeover must share the documented MIUIX spring fling behavior",
        )
        assertTrue(
            screens.contains("pagerState.springAnimateToPage(targetIndex)"),
            "programmatic adjacent-tab navigation must use MIUIX's cancellation-safe spring helper",
        )
    }

    @Test
    fun `COUI keeps native pager input fling and nested scrolling`() {
        val screens = readUi("navigation/RootChildScreens.kt")
        val nativeFling = screens.substringAfter("val pagerFlingBehavior = if (isCouiSkin) {")
            .substringBefore("} else {")
        val nativeNestedScroll = screens.substringAfter("val pagerNestedScrollConnection = if (isCouiSkin) {")
            .substringBefore("} else {")
        val nativeTabAnimation = screens.substringAfter("else if (isCouiSkin) {")
            .substringBefore("} else {")

        assertTrue(
            screens.contains("enabled = !isCouiSkin") && screens.contains("userScrollEnabled = isCouiSkin"),
            "COUI must retain native pager input while MIUIX alone enables the replacement recognizer",
        )
        assertTrue(
            nativeFling.trim() == "PagerDefaults.flingBehavior(state = pagerState)",
            "COUI must keep Foundation's default fling instead of inheriting MIUIX's spring snap",
        )
        assertTrue(
            nativeNestedScroll.contains("PagerDefaults.pageNestedScrollConnection(") &&
                nativeNestedScroll.contains("orientation = Orientation.Horizontal"),
            "COUI must keep Foundation's native horizontal nested-scroll connection",
        )
        assertTrue(
            nativeTabAnimation.contains("pagerState.animateScrollToPage(targetIndex)"),
            "COUI's adjacent-tab navigation must keep Foundation's native animation",
        )
    }

    @Test
    fun `official COUI navigation follows pager target during gestures`() {
        val bottomBar = readUi("coui/core/CouiBottomBar.kt")

        assertTrue(
            bottomBar.contains("selectedIndex = pagerState.targetPage"),
            "COUI selection must use targetPage while HorizontalPager is moving",
        )
        assertTrue(
            bottomBar.contains("pagerState = pagerState"),
            "COUI NavigationBar must receive PagerState to animate its indicator with page motion",
        )
    }
}
