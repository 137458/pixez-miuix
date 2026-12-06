package com.perol.pixez.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 网络层重试策略：只允许幂等方法重试。
 *
 * 收藏、关注、评论、账号编辑与 OAuth token 刷新都是 POST，服务端已落库但返回 5xx 时重试会造成重复提交；
 * 因此 [defaultRetry] 必须把重试限定在 GET/HEAD。
 */
class HttpClientDefaultsRetryTest {

    private fun countingClient(
        attempts: AtomicInteger,
        status: HttpStatusCode = HttpStatusCode.InternalServerError,
    ): HttpClient {
        val engine = MockEngine { _ ->
            attempts.incrementAndGet()
            respond("boom", status)
        }
        return HttpClient(engine) { defaultRetry() }
    }

    private fun throwingClient(attempts: AtomicInteger): HttpClient {
        val engine = MockEngine { _ ->
            attempts.incrementAndGet()
            throw IOException("mock connection reset")
        }
        return HttpClient(engine) { defaultRetry() }
    }

    @Test
    fun getRetriesOnServerError() = runTest {
        val attempts = AtomicInteger()
        val client = countingClient(attempts)
        runCatching { client.get("http://localhost/test") }
        assertEquals(
            HttpClientDefaults.MAX_RETRIES + 1,
            attempts.get(),
            "GET 遇 5xx 应重试到上限",
        )
        client.close()
    }

    @Test
    fun postIsNotRetriedOnServerError() = runTest {
        val attempts = AtomicInteger()
        val client = countingClient(attempts)
        runCatching { client.post("http://localhost/test") }
        assertEquals(1, attempts.get(), "POST 遇 5xx 不应重试，避免写操作重复提交")
        client.close()
    }

    @Test
    fun deleteIsNotRetriedOnServerError() = runTest {
        val attempts = AtomicInteger()
        val client = countingClient(attempts)
        runCatching { client.delete("http://localhost/test") }
        assertEquals(1, attempts.get(), "DELETE 遇 5xx 不应重试")
        client.close()
    }

    @Test
    fun getRetriesOnException() = runTest {
        val attempts = AtomicInteger()
        val client = throwingClient(attempts)
        runCatching { client.get("http://localhost/test") }
        assertEquals(
            HttpClientDefaults.MAX_RETRIES + 1,
            attempts.get(),
            "GET 遇连接异常应重试到上限",
        )
        client.close()
    }

    @Test
    fun postIsNotRetriedOnException() = runTest {
        val attempts = AtomicInteger()
        val client = throwingClient(attempts)
        runCatching { client.post("http://localhost/test") }
        assertEquals(1, attempts.get(), "POST 遇连接异常不应重试")
        client.close()
    }
}
