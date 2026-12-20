package com.perol.pixez.shared.ui.navigation.animation.system

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SystemCardTransitionCoordinatorTest {
    @Test
    fun `system opening falls back immediately for the next request`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val events = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("old"))

        val request = async {
            val handled = coordinator.requestOpen(
                sourceReady = MutableStateFlow(true),
                isCurrent = { true },
                fallbackDuringOpening = true,
            ) {
                events += "system"
                true
            }
            if (!handled) events += "fallback"
            handled
        }
        runCurrent()
        assertEquals(listOf("fallback"), events)
        assertFalse(request.await())
        assertTrue(coordinator.isBusy)
    }

    @Test
    fun `request during return still waits for the return callback`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val events = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("old"))
        coordinator.openEnded("old")
        coordinator.beginReturn("old", expectsCallback = true)

        val request = async {
            val handled = coordinator.requestOpen(
                sourceReady = MutableStateFlow(true),
                isCurrent = { true },
                fallbackDuringOpening = true,
            ) {
                events += "system"
                true
            }
            if (!handled) events += "fallback"
            handled
        }
        runCurrent()
        assertEquals(emptyList(), events)
        coordinator.returnEnded("old")
        assertTrue(request.await())
        assertEquals(listOf("system"), events)
    }

    @Test
    fun `return completion and window focus hand off only the last click`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val ready = MutableStateFlow(false)
        val opened = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("old"))
        coordinator.beginReturn("old", expectsCallback = true)

        val first = async {
            coordinator.requestOpen(ready, isCurrent = { true }) {
                opened += "first"
                true
            }
        }
        runCurrent()
        val last = async {
            coordinator.requestOpen(ready, isCurrent = { true }) {
                opened += "last"
                true
            }
        }
        runCurrent()
        assertEquals(emptyList(), opened)

        coordinator.openEnded("old")
        runCurrent()
        assertEquals(emptyList(), opened)

        coordinator.returnEnded("old")
        runCurrent()
        assertEquals(emptyList(), opened)

        ready.value = true
        assertTrue(last.await())
        assertTrue(first.await())
        assertEquals(listOf("last"), opened)
    }

    @Test
    fun `focus first still waits for return and stale completions cannot unblock a newer return`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val ready = MutableStateFlow(true)
        val opened = mutableListOf<String>()
        coordinator.beginReturn("previous", expectsCallback = true)
        coordinator.returnEnded("previous")
        coordinator.beginReturn("current", expectsCallback = true)

        val request = async {
            coordinator.requestOpen(ready, isCurrent = { true }) {
                opened += "next"
                true
            }
        }
        runCurrent()
        coordinator.openEnded("previous")
        coordinator.returnEnded("previous")
        runCurrent()
        assertEquals(emptyList(), opened)

        coordinator.returnEnded("current")
        coordinator.returnEnded("current")
        assertTrue(request.await())
        assertEquals(listOf("next"), opened)
    }

    @Test
    fun `official return completion gates handoff when the source anchor is unavailable`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val sourceAnchorAvailable = false
        val officialReturnWasPrepared = true
        val opened = mutableListOf<String>()
        coordinator.beginReturn("old", expectsCallback = officialReturnWasPrepared)

        val request = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { true }) {
                opened += "latest"
                true
            }
        }
        runCurrent()
        assertEquals(false, sourceAnchorAvailable)
        assertEquals(emptyList(), opened)

        coordinator.returnEnded("old")
        assertTrue(request.await())
        assertEquals(listOf("latest"), opened)
    }

    @Test
    fun `return without an adapter callback clears motion after the opening callback`() {
        val coordinator = SystemCardTransitionCoordinator()
        assertTrue(coordinator.beginOpening("old"))
        coordinator.beginReturn("old", expectsCallback = false)
        assertEquals(true, coordinator.isBusy)
        coordinator.openEnded("old")
        assertEquals(false, coordinator.isBusy)
    }

    @Test
    fun `child destruction without return callback still waits for the opening callback`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val opened = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("old"))
        coordinator.beginReturn("old", expectsCallback = false)
        val abandoned = mutableListOf<String>()
        coordinator.childDestroyed("old") { abandoned += "old" }

        val request = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { true }) {
                opened += "latest"
                true
            }
        }
        runCurrent()
        assertEquals(emptyList(), opened)

        coordinator.openEnded("old")
        assertTrue(request.await())
        assertEquals(listOf("latest"), opened)
        assertEquals(emptyList(), abandoned)
    }

    @Test
    fun `merged OnePlus reversal finishes with only BACK end and releases the next click`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val tracker = SystemWindowMotionPhaseTracker()
        val opened = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("old"))
        coordinator.onMotion("old", SystemWindowMotionPhase.OPENING, tracker)
        tracker.returnMotionEnabled = true
        coordinator.beginReturn("old", expectsCallback = true)
        val request = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { true }) {
                opened += "next"
                coordinator.beginOpening("next")
            }
        }
        runCurrent()
        assertEquals(emptyList(), opened)

        coordinator.onMotion("old", SystemWindowMotionPhase.RETURNED, tracker)
        runCurrent()
        assertEquals(listOf("next"), opened)
        assertTrue(request.await())
        coordinator.onMotion("old", SystemWindowMotionPhase.OPENED, null)
        coordinator.onMotion("old", SystemWindowMotionPhase.RETURNED, null)
        assertTrue(coordinator.isBusy)
        coordinator.openEnded("next")
        assertEquals(false, coordinator.isBusy)
    }

    @Test
    fun `returning first cannot discard the terminal opening event`() {
        for (end in listOf(SystemWindowMotionPhase.OPENED, SystemWindowMotionPhase.OPEN_CANCELLED)) {
            val coordinator = SystemCardTransitionCoordinator()
            val tracker = SystemWindowMotionPhaseTracker().apply { returnMotionEnabled = true }
            assertTrue(coordinator.beginOpening("old"))
            coordinator.beginReturn("old", expectsCallback = true)
            coordinator.onMotion("old", SystemWindowMotionPhase.RETURNING, tracker)
            coordinator.onMotion("old", end, tracker)
            assertEquals(SystemWindowMotionPhase.RETURNING, tracker.currentPhase)
            assertTrue(coordinator.isBusy)
            coordinator.onMotion("old", SystemWindowMotionPhase.RETURNED, tracker)
            assertEquals(false, coordinator.isBusy)
        }
    }

    @Test
    fun `expired queued click is consumed without attempting to open or falling back`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        coordinator.beginReturn("old", expectsCallback = true)
        var current = true
        var attempted = false
        val request = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { current }) {
                attempted = true
                false
            }
        }
        runCurrent()
        current = false
        coordinator.returnEnded("old")
        assertTrue(request.await())
        assertEquals(false, attempted)
    }

    @Test
    fun `failed preparation never cancels another session returning`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        val cancelled = mutableListOf<String>()
        assertTrue(coordinator.beginOpening("failed"))
        coordinator.beginReturn("old", expectsCallback = true)
        coordinator.failOpening("failed") { cancelled += "failed" }
        assertEquals(emptyList(), cancelled)
        assertEquals(false, coordinator.beginOpening("new"))

        coordinator.returnEnded("old")
        assertTrue(coordinator.beginOpening("new"))
        coordinator.failOpening("old") { cancelled += "old" }
        coordinator.failOpening("new") { cancelled += "new" }
        assertEquals(listOf("new"), cancelled)
        assertTrue(coordinator.beginOpening("retry"))
    }

    @Test
    fun `stale click cannot replace the latest queued request`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        coordinator.beginReturn("old", expectsCallback = true)
        val opened = mutableListOf<String>()
        val latest = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { true }) {
                opened += "latest"
                true
            }
        }
        runCurrent()

        assertTrue(
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { false }) {
                opened += "stale"
                true
            },
        )
        coordinator.returnEnded("old")

        assertTrue(latest.await())
        assertEquals(listOf("latest"), opened)
    }

    @Test
    fun `queued request shows immediate feedback and clears it at handoff`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        coordinator.beginReturn("old", expectsCallback = true)
        val waiting = mutableListOf<Boolean>()
        val opened = mutableListOf<String>()
        val request = async {
            coordinator.requestOpen(
                sourceReady = MutableStateFlow(true),
                isCurrent = { true },
                onWaitingChanged = { _, isWaiting -> waiting += isWaiting },
            ) {
                opened += "next"
                true
            }
        }
        runCurrent()

        assertEquals(listOf(true), waiting)
        assertEquals(emptyList(), opened)

        coordinator.returnEnded("old")

        assertTrue(request.await())
        assertEquals(listOf(true, false), waiting)
        assertEquals(listOf("next"), opened)
    }

    @Test
    fun `replaced request cleanup cannot clear the latest queued feedback`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        coordinator.beginReturn("old", expectsCallback = true)
        var visibleRequest: Any? = null
        val onWaitingChanged: (Any, Boolean) -> Unit = { request, waiting ->
            if (waiting) {
                visibleRequest = request
            } else if (visibleRequest === request) {
                visibleRequest = null
            }
        }
        val first = async {
            coordinator.requestOpen(
                sourceReady = MutableStateFlow(true),
                isCurrent = { true },
                onWaitingChanged = onWaitingChanged,
            ) { true }
        }
        runCurrent()
        val firstRequest = visibleRequest
        assertTrue(firstRequest != null)

        val latest = async {
            coordinator.requestOpen(
                sourceReady = MutableStateFlow(true),
                isCurrent = { true },
                onWaitingChanged = onWaitingChanged,
            ) { true }
        }
        runCurrent()
        val latestRequest = visibleRequest

        assertTrue(latestRequest != null)
        assertTrue(latestRequest !== firstRequest)
        assertTrue(first.await())
        assertTrue(visibleRequest === latestRequest)

        coordinator.returnEnded("old")

        assertTrue(latest.await())
        assertEquals(null, visibleRequest)
    }

    @Test
    fun `latest open failure still allows the app fallback`() = runTest {
        val coordinator = SystemCardTransitionCoordinator()
        coordinator.beginReturn("old", expectsCallback = true)
        val request = async {
            coordinator.requestOpen(MutableStateFlow(true), isCurrent = { true }) { false }
        }
        runCurrent()
        coordinator.returnEnded("old")
        assertEquals(false, request.await())
    }
}
