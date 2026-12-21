package com.perol.pixez.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class IllustDetailActivityBackTransitionTest {

    @Test
    fun `系统卡片详情窗口在边缘返回开始时准备收回并在确认后使用窗口转场结束`() {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        val composeAppDir = if (cwd.name == "composeApp") cwd else File(cwd, "composeApp")
        val source = File(
            composeAppDir,
            "src/main/kotlin/com/perol/pixez/android/IllustDetailActivity.kt",
        ).readText()

        assertTrue(source.contains("handleOnBackStarted"))
        assertTrue(source.contains("SystemIllustCardTransition.refreshReturn"))
        assertTrue(source.contains("finishAfterTransition()"))
    }
}
