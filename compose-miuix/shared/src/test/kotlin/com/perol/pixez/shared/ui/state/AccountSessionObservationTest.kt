package com.perol.pixez.shared.ui.state

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import kotlin.test.assertEquals

class AccountSessionObservationTest {
    @Test
    fun completedEventSourceDrainsPendingRefreshAndReturns() = runBlocking {
        var refreshes = 0
        val completed = withTimeoutOrNull(2_000) {
            observeAccountSessionChanges(flowOf(Unit, Unit)) { refreshes++ }
            true
        }
        assertEquals(2, refreshes)
        assertEquals(true, completed, "事件流结束后不能永远等待下一次刷新")
    }

    @Test
    fun eventDuringInitialRefreshTriggersAnotherRefresh() = runBlocking {
        val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val secondRefresh = CompletableDeferred<Unit>()
        var refreshCount = 0
        val observer = launch {
            observeAccountSessionChanges(events) {
                refreshCount += 1
                if (refreshCount == 1) {
                    events.emit(Unit)
                } else {
                    secondRefresh.complete(Unit)
                }
            }
        }

        try {
            withTimeout(5_000) { secondRefresh.await() }
            assertEquals(2, refreshCount)
        } finally {
            observer.cancelAndJoin()
        }
    }
}
