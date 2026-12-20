package com.perol.pixez.shared.ui.coui.component

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CouiDialogComponentsAccessibilityTest {

    @Test
    fun linearProgressBarExposesDeterminateAndIndeterminateProgressSemantics() {
        val source = locateDialogComponentsSource().readText()

        assertTrue(source.contains("progressBarRangeInfo"))
        assertTrue(source.contains("ProgressBarRangeInfo.Indeterminate"))
        assertTrue(source.contains("0f..1f"))
    }

    private fun locateDialogComponentsSource(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/ui/coui/component/CouiDialogComponents.kt"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("Unable to locate COUI dialog components source")
    }
}
