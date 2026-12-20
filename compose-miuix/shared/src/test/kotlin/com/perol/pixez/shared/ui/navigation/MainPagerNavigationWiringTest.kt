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
            screens.contains("HorizontalPager(\n        state = pagerState,"),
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
