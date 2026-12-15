package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.repository.SauceNaoRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SauceNaoSearchStateTest {

    private fun payload(id: Long): String = "{\"header\":{\"status\":0},\"results\":[{\"header\":{\"similarity\":\"95.5\"},\"data\":{\"pixiv_id\":$id,\"title\":\"Title $id\",\"member_name\":\"Artist $id\"}}]}"

    private suspend fun awaitIdle(state: SauceNaoSearchState) {
        withTimeout(5_000) {
            while (state.isLoading) delay(5)
        }
    }

    private suspend fun awaitResults(state: SauceNaoSearchState, expected: List<Long>) {
        withTimeout(5_000) {
            while (state.results.map { it.illustId } != expected) delay(5)
        }
    }

    @Test
    fun dismissedUploadAndLateOldResponseCannotOverwriteNewerResults() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val engine = MockEngine {
            if (calls.incrementAndGet() == 1) {
                firstStarted.complete(Unit)
                releaseFirst.await()
                respond(payload(111L), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respond(payload(222L), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val client = HttpClient(engine)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val state = SauceNaoSearchState(scope, SauceNaoRepository(client))
        try {
            state.start(byteArrayOf(1), "first.jpg")
            withTimeout(5_000) { firstStarted.await() }

            state.dismiss()
            state.start(byteArrayOf(2), "second.jpg")
            awaitResults(state, listOf(222L))
            awaitIdle(state)
            assertEquals(listOf(222L), state.results.map { it.illustId })
            assertNull(state.error)
            assertTrue(state.visible)

            releaseFirst.complete(Unit)
            delay(300)

            assertEquals(listOf(222L), state.results.map { it.illustId }, "旧上传的迟到结果不得覆盖新搜索结果")
            assertNull(state.error)
            assertFalse(state.isLoading)
            assertEquals(2, calls.get())
        } finally {
            releaseFirst.complete(Unit)
            scope.cancel()
            client.close()
            engine.close()
        }
    }

    @Test
    fun cancellingUploadOwnershipLeavesNoErrorOrStuckLoadingState() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val engine = MockEngine {
            started.complete(Unit)
            awaitCancellation()
        }
        val client = HttpClient(engine)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val state = SauceNaoSearchState(scope, SauceNaoRepository(client))
        try {
            state.start(byteArrayOf(1), "cancelled.jpg")
            withTimeout(5_000) { started.await() }

            scope.coroutineContext[Job]!!.cancelAndJoin()

            assertNull(state.error, "协程取消不能被吞成搜索失败")
            assertFalse(state.isLoading)
            assertEquals(emptyList(), state.results)
        } finally {
            scope.cancel()
            client.close()
            engine.close()
        }
    }

    @Test
    fun failedUploadExposesCauseAndRetryReplacesErrorWithLatestResults() = runBlocking {
        val calls = AtomicInteger(0)
        val engine = MockEngine {
            if (calls.incrementAndGet() == 1) {
                respond("unavailable", HttpStatusCode.ServiceUnavailable)
            } else {
                respond(payload(333L), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val client = HttpClient(engine)
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val state = SauceNaoSearchState(scope, SauceNaoRepository(client))
        try {
            state.start(byteArrayOf(3), "retry.jpg")
            awaitIdle(state)

            assertNotNull(state.error)
            assertEquals(emptyList(), state.results)
            assertFalse(state.isLoading)
            assertTrue(state.visible)

            state.retry()
            awaitResults(state, listOf(333L))
            awaitIdle(state)

            assertNull(state.error)
            assertEquals(listOf(333L), state.results.map { it.illustId })
            assertFalse(state.isLoading)
            assertEquals(2, calls.get())
        } finally {
            scope.cancel()
            client.close()
            engine.close()
        }
    }
}
