package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserDetailAccountSessionWiringTest {

    @Test
    fun `both user detail skins use the race safe account session observer`() {
        val screens = listOf(
            "ui/screens/UserDetailScreen.kt",
            "ui/coui/page/CouiUserDetailScreen.kt",
        )

        screens.forEach { relativePath ->
            val source = locateSharedSourceFile(relativePath).readText()

            assertTrue(
                source.contains("rememberAccountSession()"),
                "$relativePath must use the account observer that subscribes before reading the snapshot",
            )
            assertTrue(
                source.contains("currentAccount?.userId?.toLongOrNull()"),
                "$relativePath must derive private-tab and follow controls from the observed account",
            )
            assertTrue(
                source.contains("UserDetailSessionIdentity(currentAccount?.userId, accountSession.isLoggedIn)"),
                "$relativePath must build the refresh identity from account ID and login state",
            )
            assertTrue(
                Regex("""produceState<Result<UserDetail>\?>\([\s\S]*?retryCount,\s*sessionIdentity,\s*\)""")
                    .containsMatchIn(source),
                "$relativePath must reload user detail when account identity or login state changes",
            )
            assertTrue(
                source.contains("rememberSaveable(userDetail, currentAccount?.userId, accountSession.isLoggedIn)"),
                "$relativePath must reset follow state when the active account changes",
            )
            assertTrue(
                source.contains("pageState.userDetailFor(sessionIdentity)"),
                "$relativePath must only show or fall back to detail cached for the current account session",
            )
            assertTrue(
                source.contains("pageState.cacheUserDetail(sessionIdentity, it)"),
                "$relativePath must bind a successful detail response to its account session",
            )
            assertFalse(
                source.contains("accountRepository.loginEventFlow.collect"),
                "$relativePath must not read the initial account before subscribing to login events",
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
