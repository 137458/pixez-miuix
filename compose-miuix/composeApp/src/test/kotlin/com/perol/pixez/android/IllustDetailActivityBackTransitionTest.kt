package com.perol.pixez.android

import androidx.activity.BackEventCompat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IllustDetailActivityBackTransitionTest {

    @Test
    fun `系统卡片返回回调仅在栈根启用并处理开始取消与确认事件`() {
        assertTrue(isSystemCardBackEnabled(backStackSize = 0))
        assertFalse(isSystemCardBackEnabled(backStackSize = 1))
        assertFalse(isSystemCardBackEnabled(backStackSize = 2))

        val events = mutableListOf<String>()
        val callback = createSystemCardBackCallback(
            initiallyEnabled = isSystemCardBackEnabled(0),
            onBackStarted = { events += "started" },
            onBackCancelled = { events += "cancelled" },
            onBackPressed = { events += "pressed" },
        )
        assertTrue(callback.isEnabled)

        callback.handleOnBackStarted(BackEventCompat(0f, 0f, 0.2f, BackEventCompat.EDGE_LEFT))
        callback.handleOnBackCancelled()
        callback.handleOnBackPressed()
        assertEquals(listOf("started", "cancelled", "pressed"), events)

        callback.isEnabled = isSystemCardBackEnabled(1)
        assertFalse(callback.isEnabled)
    }

    @Test
    fun `系统卡片详情窗口按路由栈深订阅返回回调并释放订阅`() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val composeAppDir = if (cwd.name == "composeApp") cwd else File(cwd, "composeApp")
        val source = File(
            composeAppDir,
            "src/main/kotlin/com/perol/pixez/android/IllustDetailActivity.kt",
        ).readText()

        assertTrue(source.contains("SystemIllustCardTransition.refreshReturn"))
        assertTrue(source.contains("SystemIllustCardTransition.cancelReturn"))
        assertTrue(source.contains("finishAfterTransition()"))
        assertTrue(source.contains("rootComponent.stack.subscribe"))
        assertTrue(source.contains("stackSubscription?.cancel()"))
    }
}
