package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.state.StateSourceReader
import kotlin.test.Test
import kotlin.test.assertTrue

class NovelViewerLifecycleTest {

    @Test
    fun `novel loading effect is keyed by id and retry trigger`() {
        val source = StateSourceReader.readUi("screens/NovelViewerScreen.kt")

        assertTrue(
            "LaunchedEffect(novelId, loadRetryCount, novelRepository, novelHistoryRepository)" in source,
            "changing novel ID or tapping retry must restart and cancel the previous load effect",
        )
        assertTrue(
            "onClick = { loadRetryCount++ }" in source,
            "reader retry must go through the keyed loading effect",
        )
    }

    @Test
    fun `bookmark completion only updates the currently displayed novel`() {
        val source = StateSourceReader.readUi("screens/NovelViewerScreen.kt")

        assertTrue(
            "if (target.id != novelId || isBookmarkUpdating) return" in source,
            "a bookmark tap must be ignored while another operation is in flight",
        )
        assertTrue(
            "novelDetail?.id == target.id" in source && "isBookmarked = !wasBookmarked" in source,
            "a bookmark request from a previous novel must not change the current novel's icon",
        )
    }
}
