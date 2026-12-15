package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.cache.IllustMemoryCache
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TestJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 账号切换与会话内已发出的响应交错：旧响应仍归还旧调用者，但不得重新写入新会话的共享缓存。
 * 使用真实 Ktor 序列化、仓库和 SessionCache；仅网络引擎按序返回并由门控暂停首包。
 */
class SessionScopedCacheTest {
    private class OrderedServer(private val bodies: List<String>, private val contentType: String = "application/json") {
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        private val engine = MockEngine { _ ->
            val index = requests.getAndIncrement()
            if (index == 0) {
                firstStarted.complete(Unit)
                releaseFirst.await()
            }
            respond(
                content = bodies[index.coerceAtMost(bodies.lastIndex)],
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, if (contentType == "application/json") "application/json" else "text/html; charset=UTF-8"),
            )
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json(TestJson) } }
    }

    private fun illustJson(id: Long, bookmarked: Boolean, title: String) = """
        {"id":$id,"title":"$title","type":"illust",
         "image_urls":{"square_medium":"s","medium":"m","large":"l"},"restrict":0,
         "user":{"id":2,"name":"u","account":"acc","profile_image_urls":{"medium":"pm"}},
         "tags":[],"create_date":"2026-01-01T00:00:00+09:00","page_count":1,"width":100,"height":100,
         "sanity_level":2,"x_restrict":0,"meta_pages":[],"is_bookmarked":$bookmarked,"visible":true,
         "is_muted":false,"illust_ai_type":0}
    """.trimIndent()

    private fun detailBody(id: Long, bookmarked: Boolean, title: String): String {
        val illust = illustJson(id, bookmarked, title)
        return """{"illust":$illust}"""
    }

    private fun listBody(id: Long, bookmarked: Boolean, title: String): String {
        val illust = illustJson(id, bookmarked, title)
        return """{"illusts":[$illust],"next_url":null}"""
    }

    @Test
    fun `late old detail does not populate shared illust cache after session invalidation`() = runBlocking {
        val server = OrderedServer(listOf(detailBody(77, true, "old"), detailBody(77, false, "new")))
        try {
            val session = SessionCache()
            val cache = IllustMemoryCache()
            val repository = IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = cache, sessionCache = session)
            val pending = async { repository.getIllustDetail(77) }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertTrue(old.isBookmarked, "旧请求的结果仍归旧调用者")
            assertNull(repository.getCachedIllust(77), "失效前发出的详情不得回填新会话缓存")
            val current = repository.getIllustDetail(77)
            assertFalse(current.isBookmarked)
            assertEquals(2, server.requests.get())
            assertEquals(false, repository.getCachedIllust(77)?.isBookmarked, "新会话响应仍可正常写入")
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late old recommended response does not replace cache or populate illust cache after invalidation`() = runBlocking {
        val server = OrderedServer(listOf(listBody(77, true, "old"), listBody(88, false, "new")))
        try {
            val session = SessionCache()
            val cache = IllustMemoryCache()
            val repository = IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = cache, sessionCache = session)
            val pending = async { repository.getRecommendedResponse() }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertEquals(77, old.illusts.single().id)
            assertNull(repository.getCachedIllust(77), "失效前发出的推荐不得回填作品缓存")
            val current = repository.getRecommendedResponse()
            assertEquals(2, server.requests.get(), "旧响应不得污染当前会话的推荐首屏快照")
            assertEquals(88, current.illusts.single().id)
            assertEquals(false, repository.getCachedIllust(88)?.isBookmarked)
            assertNull(repository.getCachedIllust(77))
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late user works response cannot populate cache shared with a new session`() = runBlocking {
        val server = OrderedServer(listOf(listBody(77, true, "old"), listBody(88, false, "new")))
        try {
            val session = SessionCache()
            val shared = IllustMemoryCache()
            IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = shared, sessionCache = session)
            val users = UserRepository(server.client, shared)
            val pending = async { users.getUserIllustsResponse(9) }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertEquals(true, old.illusts.single().isBookmarked)
            assertNull(shared.get(77), "失效前的用户作品响应不得回填共享缓存")
            val current = users.getUserIllustsResponse(9)
            assertEquals(2, server.requests.get())
            assertEquals(false, shared.get(88)?.isBookmarked)
            assertNull(shared.get(77))
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late search response cannot populate cache shared with a new session`() = runBlocking {
        val server = OrderedServer(listOf(listBody(77, true, "old"), listBody(88, false, "new")))
        try {
            val session = SessionCache()
            val shared = IllustMemoryCache()
            IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = shared, sessionCache = session)
            val search = SearchRepository(server.client, shared)
            val pending = async { search.searchIllustResponse("風景") }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertEquals(77, old.illusts.single().id)
            assertNull(shared.get(77), "失效前的搜索结果不得回填共享缓存")
            val current = search.searchIllustResponse("風景")
            assertEquals(2, server.requests.get())
            assertEquals(false, shared.get(88)?.isBookmarked)
            assertNull(shared.get(77))
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    private fun spotlightJson(ids: List<Long>): String {
        val articles = ids.joinToString(",") { id ->
            """{"id":$id,"title":"特辑$id","pure_title":"特辑$id","thumbnail":"https://s.pximg.net/t$id","article_url":"https://www.pixivision.net/zh/a/$id","publish_date":"2026-01-01"}"""
        }
        return """{"spotlight_articles":[$articles],"next_url":null}"""
    }

    private fun detailHtml(title: String) = """
        <html><head><meta property="og:title" content="$title"></head><body>
        <article class="am__work"><a href="https://www.pixiv.net/artworks/777">作品</a><img src="https://i.pximg.net/c/600x600/777.jpg"></article>
        </body></html>
    """.trimIndent()

    @Test
    fun `late pixivision list does not replace spotlight cache after session invalidation`() = runBlocking {
        val server = OrderedServer(listOf(spotlightJson(listOf(101)), spotlightJson(listOf(202))))
        try {
            val session = SessionCache()
            val repository = PixivisionRepository(server.client, server.client, SettingsRepository(InMemorySettings()), session)
            val pending = async { repository.getSpotlightArticles("all") }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertEquals(101, old.spotlightArticles.single().id)
            assertNull(repository.getCachedSpotlightArticles("all"), "失效前的特辑列表不得覆盖新会话缓存")
            val current = repository.getSpotlightArticles("all")
            assertEquals(2, server.requests.get())
            assertEquals(202, current.spotlightArticles.single().id)
            assertEquals(202, repository.getCachedSpotlightArticles("all")?.spotlightArticles?.single()?.id)
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late pixivision detail does not replace spotlight detail cache after session invalidation`() = runBlocking {
        val server = OrderedServer(listOf(detailHtml("旧会话特辑"), detailHtml("新会话特辑")), "text/html")
        try {
            val session = SessionCache()
            val repository = PixivisionRepository(server.client, server.client, SettingsRepository(InMemorySettings()), session)
            val articleUrl = "https://www.pixivision.net/zh/a/777"
            val pending = async { repository.getSpotlightArticleDetail(articleUrl) }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            val old = pending.await()
            assertEquals("旧会话特辑", old.title)
            assertNull(repository.getCachedSpotlightDetail(articleUrl), "失效前的特辑详情不得覆盖新会话缓存")
            val current = repository.getSpotlightArticleDetail(articleUrl)
            assertEquals(2, server.requests.get())
            assertEquals("新会话特辑", current.title)
            assertEquals("新会话特辑", repository.getCachedSpotlightDetail(articleUrl)?.title)
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late related response cannot populate a new session cache`() = runBlocking {
        val server = OrderedServer(listOf(listBody(77, true, "old"), listBody(88, false, "new")))
        try {
            val session = SessionCache()
            val shared = IllustMemoryCache()
            val repository = IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = shared, sessionCache = session)
            val pending = async { repository.getIllustRelatedResponse(9) }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            assertEquals(77, pending.await().illusts.single().id)
            assertNull(shared.get(77), "失效前发出的相关作品不得回填共享缓存")
            val current = repository.getIllustRelatedResponse(9)
            assertEquals(2, server.requests.get())
            assertEquals(88, current.illusts.single().id)
            assertNull(shared.get(77))
            assertEquals(false, shared.get(88)?.isBookmarked)
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }

    @Test
    fun `late series response cannot populate a new session cache`() = runBlocking {
        val server = OrderedServer(listOf(listBody(77, true, "old"), listBody(88, false, "new")))
        try {
            val session = SessionCache()
            val shared = IllustMemoryCache()
            val repository = IllustRepository(server.client, settingsRepository = SettingsRepository(InMemorySettings()), illustCache = shared, sessionCache = session)
            val pending = async { repository.getIllustSeriesResponse(5) }
            withTimeout(5_000) { server.firstStarted.await() }
            session.invalidateAll()
            server.releaseFirst.complete(Unit)
            assertEquals(77, pending.await().illusts?.single()?.id)
            assertNull(shared.get(77), "失效前发出的系列作品不得回填共享缓存")
            val current = repository.getIllustSeriesResponse(5)
            assertEquals(2, server.requests.get())
            assertEquals(88, current.illusts?.single()?.id)
            assertNull(shared.get(77))
            assertEquals(false, shared.get(88)?.isBookmarked)
        } finally {
            server.releaseFirst.complete(Unit)
            server.client.close()
        }
    }
}
