package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.state.StateSourceReader
import kotlin.test.Test
import kotlin.test.assertTrue

class UpdateSettingScreenStateTest {

    @Test
    fun `settings changes refresh every locally remembered update preference`() {
        val source = StateSourceReader.readUi("screens/UpdateSettingScreen.kt")

        assertTrue(
            "var isOs3Effect by remember(settingsRepository, settingsChangeVersion)" in source,
            "外部更新 HyperOS 光效设置后，页面状态应从仓库重新读取",
        )
        assertTrue(
            "var autoCheckUpdate by remember(settingsRepository, settingsChangeVersion)" in source,
            "外部更新自动检查设置后，页面状态应从仓库重新读取",
        )
    }

}
