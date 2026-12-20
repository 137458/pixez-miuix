package com.perol.pixez.shared.ui.navigation.animation.system

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Main-thread handoff shared by all system card protocols. */
internal class SystemCardTransitionCoordinator {
    private data class Motion(val opening: Boolean, val returnExpected: Boolean = false)

    private val motions = MutableStateFlow(emptyMap<String, Motion>())
    private val latestRequest = MutableStateFlow<Any?>(null)

    val isBusy: Boolean get() = motions.value.isNotEmpty()

    private val hasOpeningInFlight: Boolean
        get() = motions.value.values.any { it.opening && !it.returnExpected }

    fun beginOpening(token: String): Boolean {
        if (isBusy) return false
        motions.value = mapOf(token to Motion(opening = true))
        return true
    }

    fun beginReturn(token: String, expectsCallback: Boolean) {
        val current = motions.value[token] ?: Motion(opening = false)
        setMotion(token, current.copy(returnExpected = expectsCallback))
    }

    fun openEnded(token: String) {
        val current = motions.value[token] ?: return
        setMotion(token, current.copy(opening = false))
    }

    fun returnEnded(token: String) {
        // 一加在 OPEN 途中反向收回时，只回调 BACK end。该事件结束整个会话的动画。
        motions.value -= token
    }

    fun onMotion(token: String, phase: SystemWindowMotionPhase, tracker: SystemWindowMotionPhaseTracker?) {
        // 视觉阶段只向前推进，协调状态按会话独立接收迟到的结束回调。
        tracker?.accept(phase)
        when (phase) {
            SystemWindowMotionPhase.OPENED,
            SystemWindowMotionPhase.OPEN_CANCELLED -> openEnded(token)
            SystemWindowMotionPhase.RETURNED,
            SystemWindowMotionPhase.RETURN_CANCELLED -> returnEnded(token)
            SystemWindowMotionPhase.OPENING,
            SystemWindowMotionPhase.RETURNING -> Unit
        }
    }

    fun childDestroyed(token: String, abandon: () -> Unit) {
        if (token !in motions.value) abandon()
    }

    fun failOpening(token: String, cancelPreparedOpening: () -> Unit) {
        val motion = motions.value[token] ?: return
        if (!motion.opening) return
        try {
            if (motions.value.size == 1 && !motion.returnExpected) cancelPreparedOpening()
        } finally {
            openEnded(token)
        }
    }

    private fun setMotion(token: String, updated: Motion) {
        motions.value = if (updated.opening || updated.returnExpected) {
            motions.value + (token to updated)
        } else {
            motions.value - token
        }
    }

    /** An expired or replaced click is consumed so the caller does not navigate on its behalf. */
    suspend fun requestOpen(
        sourceReady: Flow<Boolean>,
        isCurrent: () -> Boolean,
        fallbackDuringOpening: Boolean = false,
        onWaitingChanged: (request: Any, waiting: Boolean) -> Unit = { _, _ -> },
        attempt: suspend (() -> Boolean) -> Boolean,
    ): Boolean {
        if (!isCurrent()) return true
        if (fallbackDuringOpening && hasOpeningInFlight) return false
        val request = Any()
        latestRequest.value = request
        val current = { latestRequest.value === request && isCurrent() }
        if (isBusy) {
            onWaitingChanged(request, true)
            try {
                combine(motions, latestRequest, sourceReady) { active, _, ready ->
                    !current() || (active.isEmpty() && ready)
                }.first { it }
            } finally {
                onWaitingChanged(request, false)
            }
        }
        if (!current()) return true
        val launched = attempt(current)
        return launched || !current()
    }
}
