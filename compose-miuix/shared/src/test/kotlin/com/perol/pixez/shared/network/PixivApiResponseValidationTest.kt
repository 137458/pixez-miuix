package com.perol.pixez.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PixivApiResponseValidationTest {

    @Test
    fun `error response body read preserves coroutine cancellation`() = runBlocking {
        val cancellation = CancellationException("error response body read cancelled")
        val body = ByteChannel(autoFlush = true).apply { cancel(cancellation) }
        val client = HttpClient(MockEngine) {
            installPixivApiResponseValidation()
            engine {
                addHandler { respond(content = body, status = HttpStatusCode.BadRequest) }
            }
        }

        try {
            val thrown = assertFailsWith<CancellationException> {
                client.get("https://pixiv.invalid/api")
            }
            assertEquals(cancellation.message, thrown.message, "错误响应体读取必须保留取消原因")
        } finally {
            client.close()
        }
    }

    @Test
    fun `ordinary client error still becomes localized api error input`() = runBlocking {
        val client = HttpClient(MockEngine) {
            installPixivApiResponseValidation()
            engine {
                addHandler {
                    respond(
                        content = "invalid request",
                        status = HttpStatusCode.BadRequest,
                    )
                }
            }
        }

        try {
            val thrown = assertFailsWith<PixivApiException> {
                client.get("https://pixiv.invalid/api")
            }
            assertEquals(HttpStatusCode.BadRequest.value, thrown.statusCode)
            assertTrue(thrown.message.orEmpty().contains("invalid request"))
        } finally {
            client.close()
        }
    }

    @Test
    fun `oauth error response body read preserves coroutine cancellation`() = runBlocking {
        val cancellation = CancellationException("oauth error response body read cancelled")
        val body = ByteChannel(autoFlush = true).apply { cancel(cancellation) }
        val client = HttpClient(MockEngine) {
            installPixivOAuthErrorResponseValidation()
            engine {
                addHandler { respond(content = body, status = HttpStatusCode.BadRequest) }
            }
        }

        try {
            val thrown = assertFailsWith<CancellationException> {
                client.get("https://oauth.pixiv.invalid/api")
            }
            assertEquals(cancellation.message, thrown.message, "OAuth 错误响应体读取必须保留取消原因")
        } finally {
            client.close()
        }
    }

    @Test
    fun `oauth error response still exposes server message`() = runBlocking {
        val client = HttpClient(MockEngine) {
            installPixivOAuthErrorResponseValidation()
            engine {
                addHandler {
                    respond(
                        content = """{"has_error":true,"errors":{"system":{"message":"OAuth denied","code":1}}}""",
                        status = HttpStatusCode.BadRequest,
                    )
                }
            }
        }

        try {
            val thrown = assertFailsWith<PixivApiException> {
                client.get("https://oauth.pixiv.invalid/api")
            }
            assertEquals(HttpStatusCode.BadRequest.value, thrown.statusCode)
            assertTrue(thrown.message.orEmpty().contains("OAuth authentication failed: OAuth denied"))
        } finally {
            client.close()
        }
    }
}
