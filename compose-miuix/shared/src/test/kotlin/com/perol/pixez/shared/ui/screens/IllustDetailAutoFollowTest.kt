package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.data.repository.BookmarkRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.PixivApiException
import com.perol.pixez.shared.network.installPixivApiResponseValidation
import com.perol.pixez.shared.testutil.InMemorySettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

class IllustDetailAutoFollowTest {
    @Test
    fun `failed automatic follow reports HTTP failure to the page exactly once`() = runBlocking {
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine) {
            installPixivApiResponseValidation()
            engine {
                addHandler { request ->
                    requests += request.url.encodedPath
                    respond(content = "{}", status = HttpStatusCode.ServiceUnavailable)
                }
            }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { followAfterStar = true }
        val failures = mutableListOf<Throwable>()
        try {
            followAfterStarIfNeeded(
                userId = 5101L,
                settings = settings,
                bookmarkRepository = BookmarkRepository(client),
            ) { failures += it }
            assertEquals(listOf("/v1/user/follow/add"), requests)
            assertEquals(1, failures.size, "自动关注被服务端拒绝后必须向页面报告一次失败")
            val error = assertIs<PixivApiException>(failures.single())
            assertEquals(503, error.statusCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun `successful automatic follow sends the selected artist without reporting failure`() = runBlocking {
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    requests += request.url.encodedPath
                    respondOk("{}")
                }
            }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { followAfterStar = true }
        val failures = mutableListOf<Throwable>()
        try {
            followAfterStarIfNeeded(
                userId = 5202L,
                settings = settings,
                bookmarkRepository = BookmarkRepository(client),
            ) { failures += it }
            assertEquals(listOf("/v1/user/follow/add"), requests)
            assertTrue(failures.isEmpty(), "自动关注成功不得显示失败提示")
        } finally {
            client.close()
        }
    }

    @Test
    fun `disabled automatic follow does not issue a request or report failure`() = runBlocking {
        var requests = 0
        val client = HttpClient(MockEngine) {
            engine { addHandler { _ -> requests++; respondOk("{}") } }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { followAfterStar = false }
        val failures = mutableListOf<Throwable>()
        try {
            followAfterStarIfNeeded(5303L, settings, BookmarkRepository(client)) { failures += it }
            assertEquals(0, requests)
            assertTrue(failures.isEmpty())
        } finally {
            client.close()
        }
    }

    @Test
    fun `cancelled automatic follow propagates cancellation without reporting network failure`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine { addHandler { _ -> entered.complete(Unit); awaitCancellation() } }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { followAfterStar = true }
        val failures = mutableListOf<Throwable>()
        try {
            val job = launch(Dispatchers.Default) {
                try {
                    followAfterStarIfNeeded(5404L, settings, BookmarkRepository(client)) { failures += it }
                } catch (e: CancellationException) {
                    assertTrue(jobCancelledMarker.complete(e), "取消应由自动关注调用继续抛出")
                    throw e
                }
            }
            withTimeout(5_000) { entered.await() }
            job.cancelAndJoin()
            assertTrue(jobCancelledMarker.isCompleted, "自动关注必须传播协程取消")
            assertTrue(failures.isEmpty(), "取消不是用户可见的关注失败")
        } finally {
            client.close()
        }
    }

    private val jobCancelledMarker = CompletableDeferred<CancellationException>()
}