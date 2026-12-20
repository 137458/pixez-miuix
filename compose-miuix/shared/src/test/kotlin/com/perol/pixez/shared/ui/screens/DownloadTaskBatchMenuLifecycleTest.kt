package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadTaskBatchMenuLifecycleTest {

    @Test
    fun `batch menu remains composed while its visibility state drives glass dismissal`() {
        val source = locateSharedSourceFile("ui/screens/DownloadTaskScreen.kt")
            .readText()
            .replace("\r\n", "\n")

        assertFalse(
            Regex("if\\s*\\(\\s*showBatchMenu\\s*\\)\\s*\\{\\s*BatchActionMenu\\s*\\(")
                .containsMatchIn(source),
            "the batch menu must remain composed while GlassBottomSheet runs its exit transition",
        )
        assertTrue(
            Regex("BatchActionMenu\\s*\\(\\s*show\\s*=\\s*showBatchMenu\\s*,")
                .containsMatchIn(source),
            "the screen must pass the live visibility state into the batch menu wrapper",
        )
        assertTrue(
            Regex("GlassBottomSheet\\s*\\(\\s*show\\s*=\\s*show\\s*,")
                .containsMatchIn(source),
            "the MIUIX sheet must receive the visibility state instead of a constant true",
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
