package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountEditSessionWiringTest {

    @Test
    fun `both account edit skins reload and submit against the form account`() {
        val screens = listOf(
            "ui/screens/AccountEditScreen.kt",
            "ui/coui/page/CouiAccountEditScreen.kt",
        )

        screens.forEach { relativePath ->
            val source = locateSharedSourceFile(relativePath).readText()

            assertTrue(
                source.contains("rememberAccountSession()"),
                "$relativePath must observe login and account-switch events",
            )
            assertTrue(
                source.contains("LaunchedEffect(accountRepository, accountSession.user?.userId, accountSession.isLoggedIn)"),
                "$relativePath must reload account-specific form values when the session identity changes",
            )
            assertTrue(
                source.contains("val formAccount = account ?: return") &&
                    source.contains("accountRepository.editAccount(") &&
                    source.contains("expectedUserId = formAccount.userId"),
                "$relativePath must bind the account update to the account that supplied the form values",
            )
            assertTrue(
                source.contains("enabled = !isSaving && account != null"),
                "$relativePath must not submit before a current account has loaded",
            )
            assertFalse(
                source.contains("LaunchedEffect(Unit)"),
                "$relativePath must not retain account details after a session switch",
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
