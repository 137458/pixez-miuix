package com.perol.pixez.android

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.io.File

class IntentTextSharePolicyTest {

    @Test
    fun `MainActivity delegates shared text MIME validation to the text intent policy`() {
        val source = locateMainActivity().readText()

        assertTrue(
            source.contains("isTextPlainShareMimeType(intent.type)"),
            "MainActivity should accept text/plain MIME parameters through the tested share policy",
        )
    }

    @Test
    fun `accepts text plain with charset parameter`() {
        assertTrue(isTextPlainShareMimeType("text/plain; charset=utf-8"))
    }

    @Test
    fun `accepts case and whitespace variations of text plain`() {
        assertTrue(isTextPlainShareMimeType(" Text/Plain ; charset=UTF-8"))
    }

    @Test
    fun `rejects other MIME types and missing type`() {
        assertFalse(isTextPlainShareMimeType("text/html"))
        assertFalse(isTextPlainShareMimeType(null))
    }

    private fun locateMainActivity(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/android/MainActivity.kt"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "composeApp/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/composeApp/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("Unable to locate MainActivity.kt")
    }
}
