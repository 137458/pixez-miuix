package com.perol.pixez.android.widget

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PixEzAppWidgetCommitCoordinatorTest {

    @Test
    fun `旧刷新在较新刷新开始后完成时会被丢弃且不覆盖桌面小组件`() = runBlocking {
        val coordinator = WidgetCommitCoordinator()
        val committed = mutableListOf<String>()

        val first = coordinator.begin(appWidgetId = 10)
        val second = coordinator.begin(appWidgetId = 10)

        assertTrue(coordinator.commitIfLatest(10, second) { committed += "second" })
        assertFalse(coordinator.commitIfLatest(10, first) { committed += "first" })
        assertEquals(listOf("second"), committed)
    }

    @Test
    fun `不同小组件实例的提交代数相互隔离`() = runBlocking {
        val coordinator = WidgetCommitCoordinator()
        val committed = mutableListOf<String>()

        val widget1 = coordinator.begin(appWidgetId = 1)
        val widget2 = coordinator.begin(appWidgetId = 2)

        assertTrue(coordinator.commitIfLatest(1, widget1) { committed += "w1" })
        assertTrue(coordinator.commitIfLatest(2, widget2) { committed += "w2" })
        assertEquals(listOf("w1", "w2"), committed)
    }
}
