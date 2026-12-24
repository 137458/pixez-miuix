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

    @Test
    fun `COUI 小说阅读器同步具备结构化加载取消与收藏防重入保护`() {
        val couiSource = StateSourceReader.readUi("coui/page/CouiNovelViewerScreen.kt")

        assertTrue(
            "LaunchedEffect(novelId, loadRetryCount, novelRepository, novelHistoryRepository)" in couiSource,
            "COUI 小说阅读器切换作品或重试时必须通过 keyed LaunchedEffect 取消旧加载任务",
        )
        assertTrue(
            "onAction = { loadRetryCount++ }" in couiSource,
            "COUI 小说阅读器重试按钮必须触发 keyed 重载",
        )
        assertTrue(
            "if (target.id != novelId || isBookmarkUpdating) return" in couiSource &&
                "novelDetail?.id == target.id" in couiSource,
            "COUI 小说收藏必须防止并发重入并校验当前作品归属",
        )
    }
}
