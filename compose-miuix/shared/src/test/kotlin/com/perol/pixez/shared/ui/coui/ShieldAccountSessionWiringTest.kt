package com.perol.pixez.shared.ui.coui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class ShieldAccountSessionWiringTest {

    @Test
    fun `both shield skins bind AI preference state and loading to the active account`() {
        val screens = listOf(
            "ui/screens/ShieldScreen.kt",
            "ui/coui/page/CouiShieldScreen.kt",
        )

        screens.forEach { relativePath ->
            val source = locateSharedSourceFile(relativePath).readText()
            assertTrue(
                source.contains("rememberAccountSession()"),
                "$relativePath must observe active account changes",
            )
            assertTrue(
                source.contains("val accountSessionKey = accountSession.user?.userId to accountSession.isLoggedIn"),
                "$relativePath must derive a stable key from account identity and login state",
            )
            assertTrue(
                source.contains("remember(accountSessionKey) { mutableStateOf<Boolean?>(null) }"),
                "$relativePath must clear the previous account preference as soon as identity changes",
            )
            assertTrue(
                source.contains("LaunchedEffect(accountSessionKey, aiLoadAttempt)"),
                "$relativePath must reload the preference for a new account and cancel the old load",
            )
            assertTrue(
                source.contains("remember(accountSessionKey) { mutableStateOf(false) }"),
                "$relativePath must not carry an in-progress update into another account session",
            )
        }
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
