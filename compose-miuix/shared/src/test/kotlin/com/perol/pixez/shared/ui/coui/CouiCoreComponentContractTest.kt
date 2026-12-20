package com.perol.pixez.shared.ui.coui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CouiCoreComponentContractTest {

    @Test
    fun `text button forwards horizontal padding to official COUI button content`() {
        val source = locateSharedSourceFile("ui/coui/core/CouiStates.kt").readText()
        val button = source.substringAfter("internal fun CouiTextButton(")
            .substringBefore("internal fun CouiPlaceholder(")

        assertTrue(
            button.contains("contentPadding =") && button.contains("horizontalPadding"),
            "CouiTextButton must apply horizontalPadding through the official Button contentPadding parameter",
        )
        assertTrue(
            button.contains("calculateTopPadding()") && button.contains("calculateBottomPadding()"),
            "CouiTextButton must preserve the official Button vertical content padding",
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
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
