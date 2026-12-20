package com.perol.pixez.shared.ui.state

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.assertEquals

class AccountSessionObservationTest {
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
