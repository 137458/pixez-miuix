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

class StarAfterSaveFeedbackTest {
    @Test
    fun `failed automatic bookmark bookmarks nothing and reports server failure once`() = runBlocking {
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
        val settings = SettingsRepository(InMemorySettings()).apply { starAfterSave = true }
        val failures = mutableListOf<Throwable>()
        var marked = false
        try {
            starAfterSaveIfNeeded(
                illustId = 6101L,
                isBookmarked = false,
                settings = settings,
                bookmarkRepository = BookmarkRepository(client),
                onBookmarked = { marked = true },
                onFailure = { failures += it },
            )
            assertEquals(listOf("/v2/illust/bookmark/add"), requests)
            assertTrue(!marked, "收藏请求失败不得把本地状态改为已收藏")
            assertEquals(1, failures.size, "自动收藏被服务端拒绝后必须向页面报告一次失败")
            assertEquals(503, assertIs<PixivApiException>(failures.single()).statusCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun `successful automatic bookmark marks the target artwork without failure feedback`() = runBlocking {
        val requests = mutableListOf<String>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    requests += request.url.encodedPath
                    respondOk("{}")
                }
            }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { starAfterSave = true }
        val failures = mutableListOf<Throwable>()
        var marked = false
        try {
            starAfterSaveIfNeeded(
                illustId = 6202L,
                isBookmarked = false,
                settings = settings,
                bookmarkRepository = BookmarkRepository(client),
                onBookmarked = { marked = true },
                onFailure = { failures += it },
            )
            assertEquals(listOf("/v2/illust/bookmark/add"), requests)
            assertTrue(marked, "自动收藏成功应更新已收藏状态")
            assertTrue(failures.isEmpty(), "自动收藏成功不得报告失败")
        } finally {
            client.close()
        }
    }

    @Test
    fun `disabled or already bookmarked automatic bookmark does not issue requests or failures`() = runBlocking {
        var requests = 0
        val client = HttpClient(MockEngine) {
            engine { addHandler { _ -> requests++; respondOk("{}") } }
        }
        val disabled = SettingsRepository(InMemorySettings()).apply { starAfterSave = false }
        val enabled = SettingsRepository(InMemorySettings()).apply { starAfterSave = true }
        val failures = mutableListOf<Throwable>()
        var marked = false
        try {
            val repo = BookmarkRepository(client)
            starAfterSaveIfNeeded(6303L, false, disabled, repo, onBookmarked = { marked = true }, onFailure = { failures += it })
            starAfterSaveIfNeeded(6404L, true, enabled, repo, onBookmarked = { marked = true }, onFailure = { failures += it })
            assertEquals(0, requests)
            assertTrue(!marked && failures.isEmpty())
        } finally {
            client.close()
        }
    }

    @Test
    fun `cancelled automatic bookmark propagates cancellation without reporting failure`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine { addHandler { _ -> entered.complete(Unit); awaitCancellation() } }
        }
        val settings = SettingsRepository(InMemorySettings()).apply { starAfterSave = true }
        val failures = mutableListOf<Throwable>()
        val cancelled = CompletableDeferred<Unit>()
        try {
            val job = launch(Dispatchers.Default) {
                try {
                    starAfterSaveIfNeeded(6505L, false, settings, BookmarkRepository(client)) { failures += it }
                } catch (e: CancellationException) {
                    cancelled.complete(Unit)
                    throw e
                }
            }
            withTimeout(5_000) { entered.await() }
            job.cancelAndJoin()
            assertTrue(cancelled.isCompleted, "自动收藏必须传播协程取消")
            assertTrue(failures.isEmpty(), "取消不是用户可见的收藏失败")
        } finally {
            client.close()
        }
    }
}