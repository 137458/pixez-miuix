package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MiuixGlassSheetLifecycleTest {

    @Test
    fun `重新打开筛选时应丢弃上次取消的草稿`() {
        val sheet = locateSharedSourceFile("ui/screens/SearchFilterSection.kt").readText()
        assertTrue(
            Regex("""LaunchedEffect\(show\)\s*\{\s*if \(show\) draftState = filterState""").containsMatchIn(sheet),
            "每次打开都须从已应用的筛选条件初始化，关闭动画期间保留草稿",
        )
    }

    @Test
    fun `search glass sheets stay composed and receive their visible state`() {
        val searchScreen = locateSharedSourceFile("ui/screens/SearchScreen.kt").readText()
        val filterSheet = locateSharedSourceFile("ui/screens/SearchFilterSection.kt").readText()
        val sauceNaoSheet = locateSharedSourceFile("ui/screens/SauceNaoBottomSheet.kt").readText()

        assertFalse(
            searchScreen.contains("if (showFilterSheet)"),
            "the filter sheet must remain composed while its close transition runs",
        )
        assertTrue(
            searchScreen.contains("show = showFilterSheet"),
            "the filter sheet visibility must follow the screen state",
        )
        assertFalse(
            searchScreen.contains("if (sauceNaoState.visible)"),
            "the SauceNAO sheet must remain composed while its close transition runs",
        )
        assertTrue(
            searchScreen.contains("show = sauceNaoState.visible"),
            "the SauceNAO sheet visibility must follow the search state",
        )
        assertTrue(
            filterSheet.contains("show = show"),
            "the filter wrapper must forward the transition state to GlassBottomSheet",
        )
        assertTrue(
            sauceNaoSheet.contains("show = show"),
            "the SauceNAO wrapper must forward the transition state to GlassBottomSheet",
        )
    }

    @Test
    fun `filter sheet consumes progressive header and navigation inset padding`() {
        val filterSheet = locateSharedSourceFile("ui/screens/SearchFilterSection.kt").readText()

        assertTrue(
            filterSheet.contains("progressiveBlur = true"),
            "the filter sheet must use GlassBottomSheet's progressive header blur while its body scrolls",
        )
        assertTrue(
            filterSheet.contains(") { innerPadding ->") && filterSheet.contains(".padding(innerPadding)"),
            "the scrollable sheet body must consume the header padding provided by GlassBottomSheet",
        )
        assertTrue(
            filterSheet.contains(".navigationBarsPadding()") &&
                !filterSheet.contains("WindowInsets.navigationBars.asPaddingValues()"),
            "navigation-bar insets must be applied through Compose's inset modifier, not manually added to dp padding",
        )
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var directory: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (directory != null) {
            val direct = File(directory, suffix)
            if (direct.isFile) return direct
            val nested = File(directory, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(directory, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            directory = directory.parentFile
        }
        error("未找到共享源码文件: $relativePath")
    }
}
