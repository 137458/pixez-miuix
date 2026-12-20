package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.state.StateSourceReader
import kotlin.test.Test
import kotlin.test.assertTrue

class RankingScreenStateTest {

    @Test
    fun `refresh scrolls the visible grid state`() {
        val source = StateSourceReader.readUi("screens/RankingScreen.kt")

        assertTrue(
            "state = gridState," in source,
            "排行榜刷新滚动所用的 state 必须传给当前展示的网格",
        )
    }
}
