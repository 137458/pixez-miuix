package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MiuixDetailTagLifecycleTest {

    @Test
    fun `关闭动画期间重开相同标签列表也不能继承上次的勾选`() {
        val dialog = locateSharedSourceFile("ui/screens/BookTagSelectDialog.kt").readText()
        assertTrue(
            Regex("""LaunchedEffect\(show\)\s*\{\s*if \(show\) selected = emptySet""").containsMatchIn(dialog),
            "重开弹窗必须清空选择，不能依赖延迟清理标签列表触发重置",
        )
    }

    @Test
    fun `tag action sheet remains composed while its exit transition runs`() {
        val source = locateSharedSourceFile("ui/screens/IllustDetailInfoSection.kt").readText()

        assertTrue(
            Regex("GlassBottomSheet\\([\\s\\S]*?show\\s*=\\s*showTagMenu").containsMatchIn(source),
            "the tag action sheet must receive its visibility state",
        )
        assertTrue(
            source.contains("onDismissRequest = { showTagMenu = false }"),
            "dismiss must start the sheet transition without dropping its tag content",
        )
        assertFalse(
            Regex("menuTag\\?\\.let \\{ tag ->\\s*GlassBottomSheet").containsMatchIn(source),
            "the tag wrapper must remain composed after dismissal starts",
        )
    }

    @Test
    fun `bookmark tag dialog remains composed until its exit transition completes`() {
        val actions = locateSharedSourceFile("ui/screens/IllustDetailActions.kt").readText()
        val dialog = locateSharedSourceFile("ui/screens/BookTagSelectDialog.kt").readText()

        assertTrue(
            Regex("MiuixBookTagSelectDialog\\([\\s\\S]*?show\\s*=\\s*showBookTagDialog")
                .containsMatchIn(actions),
            "the bookmark dialog must stay composed and receive its visibility state",
        )
        assertTrue(
            actions.contains("DelayedClearEffect(showBookTagDialog, pendingBookTags)"),
            "dialog content must remain available during the exit transition and clear afterward",
        )
        assertTrue(
            Regex("GlassDialog\\([\\s\\S]*?show\\s*=\\s*show").containsMatchIn(dialog),
            "the MIUIX dialog must animate from its show state",
        )
        assertTrue(
            actions.contains("MiuixBookTagSelectDialog(") && actions.contains("show = showBookTagDialog"),
            "the default MIUIX implementation must receive the retained visibility state",
        )
        assertTrue(
            Regex("MiuixBookTagSelectDialog\\([\\s\\S]*?tags = pending\\.orEmpty\\(\\),\\s*show = showBookTagDialog")
                .containsMatchIn(actions),
            "the MIUIX wrapper must remain composed even when no tag list is pending",
        )
        assertTrue(
            actions.contains("if (targetIllust != null && !showBookTagDialog)") &&
                actions.contains("if (showBookTagDialog && currentPending != null)"),
            "退场延迟清理期间应阻止重复确认并允许重新打开收藏标签弹窗",
        )
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("未找到共享源码文件: $relativePath")
    }
}
