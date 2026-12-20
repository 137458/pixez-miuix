package com.perol.pixez.shared.ui.coui.component

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CouiAssistChipAccessibilityTest {

    @Test
    fun `assist chip exposes selected state and a 48dp minimum touch target`() {
        val source = locateSharedSourceFile("ui/coui/component/CouiChip.kt").readText()

        assertTrue(
            source.contains("toggleableState = if (selected)") &&
                source.contains("semantics(mergeDescendants = true)") &&
                source.contains("role = Role.Checkbox"),
            "筛选胶囊应向无障碍服务公开可切换的选中状态",
        )
        assertTrue(
            source.contains("widthIn(min = 48.dp)") &&
                source.contains("heightIn(min = 48.dp)"),
            "筛选胶囊触摸目标宽高均至少为 48dp",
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
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
