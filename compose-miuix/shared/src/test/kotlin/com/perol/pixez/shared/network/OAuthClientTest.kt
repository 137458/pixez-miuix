package com.perol.pixez.shared.network

import com.perol.pixez.shared.data.model.Account
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.OAuthProfileImageUrls
import com.perol.pixez.shared.data.model.OAuthUser
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNull

class OAuthClientTest {

    private fun successfulTokenResponse(): String = Json.encodeToString(
        Account(
            response = AccountResponse(
                accessToken = "access-token",
                expiresIn = 3600,
                tokenType = "bearer",
                scope = "",
                refreshToken = "refresh-token",
                user = OAuthUser(
                    profileImageUrls = OAuthProfileImageUrls("small", "medium", "large"),
                    id = "42",
                    name = "test-user",
                    account = "test-account",
                    mailAddress = "test@example.com",
                    isPremium = false,
                    xRestrict = 0,
                    isMailAuthorized = true,
                ),
            ),
        ),
    )

    @Test
    fun `repeated browser login reuses verifier until token exchange succeeds`() = runTest {
        var returnSuccess = false
        val submittedVerifiers = mutableListOf<String?>()
        val responseBody = successfulTokenResponse()
        val client = HttpClient(
            MockEngine { request ->
                val form = request.body as FormDataContent
                submittedVerifiers += form.formData["code_verifier"]
                if (!returnSuccess) throw IOException("temporary network failure")
                respond(
                    content = responseBody,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(HttpClientDefaults.commonJson)
            }
        }
        val oauthClient = DefaultOAuthClient(client)

        try {
            val firstLoginUrl = oauthClient.buildLoginUrl()
            val secondLoginUrl = oauthClient.buildLoginUrl(create = true)
            val firstChallenge = Url(firstLoginUrl).parameters["code_challenge"]
            val secondChallenge = Url(secondLoginUrl).parameters["code_challenge"]
            val pendingVerifier = oauthClient.lastCodeVerifier

            assertEquals(firstChallenge, secondChallenge, "a pending browser authorization must reuse its PKCE challenge")
            assertFails { oauthClient.exchangeCodeForToken("authorization-code") }
            assertEquals(pendingVerifier, oauthClient.lastCodeVerifier, "a failed exchange must retain its verifier")

            returnSuccess = true
            oauthClient.exchangeCodeForToken("authorization-code")

            assertEquals(listOf(pendingVerifier, pendingVerifier), submittedVerifiers)
            assertNull(oauthClient.lastCodeVerifier, "a successful exchange must clear the pending verifier")
        } finally {
            client.close()
        }
    }

    @Test
    fun `concurrent callback cannot reuse verifier after first exchange succeeds`() = runTest {
        val firstRequestStarted = CompletableDeferred<Unit>()
        val secondRequestStarted = CompletableDeferred<Unit>()
        val releaseFirstRequest = CompletableDeferred<Unit>()
        val requestCount = java.util.concurrent.atomic.AtomicInteger()
        val client = HttpClient(
            MockEngine {
                when (requestCount.incrementAndGet()) {
                    1 -> {
                        firstRequestStarted.complete(Unit)
                        releaseFirstRequest.await()
                    }
                    2 -> secondRequestStarted.complete(Unit)
                }
                respond(
                    content = successfulTokenResponse(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(HttpClientDefaults.commonJson)
            }
        }
        val oauthClient = DefaultOAuthClient(client)

        try {
            oauthClient.buildLoginUrl()
            val firstExchange = async { oauthClient.exchangeCodeForToken("first-code") }
            firstRequestStarted.await()
            val secondExchange = async {
                try {
                    oauthClient.exchangeCodeForToken("second-code")
                    null
                } catch (error: Exception) {
                    error
                }
            }

            val duplicateRequestEntered = withTimeoutOrNull(250) {
                secondRequestStarted.await()
                true
            } ?: false
            releaseFirstRequest.complete(Unit)

            firstExchange.await()
            val secondError = secondExchange.await()

            assertFalse(duplicateRequestEntered, "the second callback must wait until the first exchange resolves")
            assertIs<IllegalArgumentException>(secondError, "the completed exchange must consume the pending verifier")
            assertEquals(1, requestCount.get(), "only the first callback may reach the token endpoint")
        } finally {
            releaseFirstRequest.complete(Unit)
            client.close()
        }
    }
}
