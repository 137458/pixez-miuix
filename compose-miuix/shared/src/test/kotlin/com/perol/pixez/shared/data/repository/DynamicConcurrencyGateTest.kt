package com.perol.pixez.shared.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DynamicConcurrencyGateTest {
    @Test
    fun `取消已获唤醒的等待者不会丢失其他等待者的许可`() {
        val dispatcher = ManualDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val gate = DynamicConcurrencyGate(limitProvider = { 1 })
        val releaseFirst = CompletableDeferred<Unit>()
        var firstEntered = false
        var canceledEntered = false
        var survivorEntered = false

        val first = scope.launch {
            gate.withPermit {
                firstEntered = true
                releaseFirst.await()
            }
        }
        dispatcher.drain()
        assertTrue(firstEntered, "首个任务应占用唯一许可")

        val canceledWaiter = scope.launch {
            gate.withPermit {
                canceledEntered = true
                awaitCancellation()
            }
        }
        val survivor = scope.launch {
            gate.withPermit {
                survivorEntered = true
                awaitCancellation()
            }
        }
        dispatcher.drain()
        assertFalse(canceledEntered || survivorEntered, "并发上限为 1 时，后续任务必须等待")

        releaseFirst.complete(Unit)
        // 只推进首个任务释放许可；此时唤醒已交给第一个等待者。
        assertTrue(dispatcher.runNext(), "释放许可后应推进首个任务")
        canceledWaiter.cancel()
        dispatcher.drain()
        try {
            assertTrue(
                survivorEntered,
                "获得唤醒的等待者取消后，其他等待者必须继承可用许可",
            )
        } finally {
            scope.cancel()
            dispatcher.drain()
        }
    }

    @Test
    fun `取消仍在排队的等待者不阻止后续等待者获得许可`() {
        val dispatcher = ManualDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val gate = DynamicConcurrencyGate(limitProvider = { 1 })
        val releaseFirst = CompletableDeferred<Unit>()
        var canceledEntered = false
        var survivorEntered = false

        val first = scope.launch {
            gate.withPermit {
                releaseFirst.await()
            }
        }
        val canceledWaiter = scope.launch {
            gate.withPermit {
                canceledEntered = true
                awaitCancellation()
            }
        }
        val survivor = scope.launch {
            gate.withPermit {
                survivorEntered = true
                awaitCancellation()
            }
        }
        dispatcher.drain()
        assertFalse(canceledEntered || survivorEntered, "并发上限为 1 时，后续任务必须等待")

        canceledWaiter.cancel()
        dispatcher.drain()
        releaseFirst.complete(Unit)
        dispatcher.drain()
        try {
            assertTrue(survivorEntered, "取消排队中的等待者不得吞掉后续任务的许可")
        } finally {
            scope.cancel()
            dispatcher.drain()
        }
    }

    @Test
    fun `调高并发上限后所有新增许可立即交给等待者`() {
        val dispatcher = ManualDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        var limit = 1
        val capacity = MutableStateFlow(0)
        val gate = DynamicConcurrencyGate(limitProvider = { limit }, capacityVersion = capacity)
        val releaseFirst = CompletableDeferred<Unit>()
        val entered = mutableListOf<String>()

        scope.launch {
            gate.withPermit {
                entered += "A"
                releaseFirst.await()
            }
        }
        repeat(2) { index ->
            scope.launch {
                gate.withPermit {
                    entered += ("B" + index)
                    awaitCancellation()
                }
            }
        }
        dispatcher.drain()
        try {
            assertEquals(listOf("A"), entered, "上限为 1 时其余任务必须排队")
            limit = 3
            capacity.value++
            dispatcher.drain()
            assertEquals(setOf("A", "B0", "B1"), entered.toSet(), "上限调为 3 后应同时放行两个等待者")
        } finally {
            scope.cancel()
            dispatcher.drain()
        }
    }

    @Test
    fun `取消任务释放许可时争用门控锁不得永久泄漏并发名额`() = runBlocking {
        val secondLimitRead = CountDownLatch(1)
        val allowSecondLimitRead = CountDownLatch(1)
        val limitCalls = AtomicInteger(0)
        val gate = DynamicConcurrencyGate(limitProvider = {
            if (limitCalls.incrementAndGet() == 2) {
                secondLimitRead.countDown()
                allowSecondLimitRead.await(5, TimeUnit.SECONDS)
            }
            1
        })
        val firstEntered = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Boolean>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val first = scope.launch {
                gate.withPermit {
                    firstEntered.complete(Unit)
                    awaitCancellation()
                }
            }
            withTimeout(2_000) { firstEntered.await() }
            val second = scope.launch {
                gate.withPermit { secondEntered.complete(true) }
            }
            assertTrue(secondLimitRead.await(2, TimeUnit.SECONDS), "第二个任务应已进入门控临界区")

            first.cancel()
            withTimeout(2_000) { first.join() }
            allowSecondLimitRead.countDown()

            val entered = withTimeoutOrNull(2_000) { secondEntered.await() }
            assertEquals(true, entered, "取消任务释放被占用的并发名额后，排队任务必须能取得许可")
            withTimeout(2_000) { second.join() }
        } finally {
            allowSecondLimitRead.countDown()
            scope.cancel()
        }
    }

    private class ManualDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.addLast(block)
        }

        fun runNext(): Boolean {
            val next = queue.removeFirstOrNull() ?: return false
            next.run()
            return true
        }

        fun drain() {
            var steps = 0
            while (runNext()) {
                check(++steps < MAX_STEPS) { "调度队列未收敛" }
            }
        }

        private companion object {
            const val MAX_STEPS = 10_000
        }
    }
}