package com.perol.pixez.shared.ui.state

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.local.SqlDelightAuthTokenStorage
import com.perol.pixez.shared.data.local.account.Account as StoredAccount
import com.perol.pixez.shared.data.local.account.AccountDatabase
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.OAuthProfileImageUrls
import com.perol.pixez.shared.data.model.OAuthUser
import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.data.repository.UserRepository
import com.perol.pixez.shared.network.AuthExpirySignal
import com.perol.pixez.shared.network.AuthTokenStorage
import com.perol.pixez.shared.network.DefaultOAuthClient
import com.perol.pixez.shared.network.PixivApiException
import com.perol.pixez.shared.network.installPixivApiResponseValidation
import com.perol.pixez.shared.testutil.TestJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class ShieldAiPreferenceTest {
    private data class Reply(val status: HttpStatusCode, val body: String)

    private class Fixture {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { AccountDatabase.Schema.create(it) }
        private var active: String? = null
        val storage = SqlDelightAuthTokenStorage(
            driver,
            getActiveUserId = { active },
            setActiveUserId = { active = it },
            encryptFn = { it },
            decryptFn = { it },
        )
        val replies = mutableListOf<Reply>()
        val paths = mutableListOf<String>()
        val methods = mutableListOf<HttpMethod>()
        val client = HttpClient(MockEngine) {
            install(ContentNegotiation) { json(TestJson) }
            installPixivApiResponseValidation()
            engine {
                addHandler { request ->
                    paths += request.url.encodedPath
                    methods += request.method
                    val reply = replies.removeAt(0)
                    respond(
                        content = reply.body,
                        status = reply.status,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            }
        }

        fun accounts(tokens: AuthTokenStorage = storage) =
            AccountRepository(DefaultOAuthClient(client), tokens, client, SessionCache(), AuthExpirySignal())

        fun users() = UserRepository(client, com.perol.pixez.shared.data.cache.IllustMemoryCache())

        suspend fun seed(userId: String) {
            storage.saveAccount(AccountResponse(
                accessToken = "access-$userId",
                expiresIn = 3600,
                tokenType = "bearer",
                scope = "",
                refreshToken = "refresh-$userId",
                user = OAuthUser(
                    profileImageUrls = OAuthProfileImageUrls(px16x16 = "a", px50x50 = "b", px170x170 = "c"),
                    id = userId,
                    name = "user-$userId",
                    account = "account-$userId",
                    mailAddress = "user-$userId@example.test",
                    isPremium = false,
                    xRestrict = 0,
                    isMailAuthorized = true,
                ),
            ))
        }

        fun close() {
            client.close()
            driver.close()
        }
    }

    @Test
    fun `logged in account reads both server preference values without changing them`() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.replies += listOf(
                Reply(HttpStatusCode.OK, "{\"show_ai\":true}"),
                Reply(HttpStatusCode.OK, "{\"show_ai\":false}"),
            )
            fixture.seed("8101")
            val first = assertIs<ShieldAiPreferenceLoad.Loaded>(loadShieldAiPreference(fixture.accounts(), fixture.users()))
            assertTrue(first.showAI)
            val second = assertIs<ShieldAiPreferenceLoad.Loaded>(loadShieldAiPreference(fixture.accounts(), fixture.users()))
            assertFalse(second.showAI)
            assertEquals(listOf("/v1/user/ai-show-settings", "/v1/user/ai-show-settings"), fixture.paths)
            assertEquals(listOf(HttpMethod.Get, HttpMethod.Get), fixture.methods)
            assertTrue(fixture.replies.isEmpty(), "测试应实际消费两次服务端响应")
        } finally { fixture.close() }
    }

    @Test
    fun `no account keeps AI preference hidden without sending a request`() = runBlocking {
        val fixture = Fixture()
        try {
            assertSame(ShieldAiPreferenceLoad.NotLoggedIn, loadShieldAiPreference(fixture.accounts(), fixture.users()))
            assertTrue(fixture.paths.isEmpty(), "未登录不应读取账号级 AI 偏好")
        } finally { fixture.close() }
    }

    @Test
    fun `server failure is distinct from logged out and a retry loads the real value`() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.replies += listOf(
                Reply(HttpStatusCode.ServiceUnavailable, "{\"message\":\"unavailable\"}"),
                Reply(HttpStatusCode.OK, "{\"show_ai\":false}"),
            )
            fixture.seed("8202")
            val failed = assertIs<ShieldAiPreferenceLoad.Failed>(loadShieldAiPreference(fixture.accounts(), fixture.users()))
            assertEquals(503, assertIs<PixivApiException>(failed.error).statusCode)
            val retried = assertIs<ShieldAiPreferenceLoad.Loaded>(loadShieldAiPreference(fixture.accounts(), fixture.users()))
            assertFalse(retried.showAI)
            assertEquals(2, fixture.paths.count { it == "/v1/user/ai-show-settings" })
        } finally { fixture.close() }
    }

    @Test
    fun `local account read failure is reported instead of pretending the user is logged out`() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("8303")
            val failure = IllegalStateException("simulated account storage failure")
            val unreadable = object : AuthTokenStorage by fixture.storage {
                override suspend fun getCurrentAccount(): StoredAccount? = throw failure
            }
            val failed = assertIs<ShieldAiPreferenceLoad.Failed>(loadShieldAiPreference(fixture.accounts(unreadable), fixture.users()))
            assertEquals(failure.message, assertIs<IllegalStateException>(failed.error).message)
            assertTrue(fixture.paths.isEmpty(), "账号状态未知时不应误发 AI 偏好请求")
        } finally { fixture.close() }
    }

    @Test
    fun `cancellation while waiting for AI preference propagates without a failed result`() = runBlocking {
        val fixture = Fixture()
        val started = CompletableDeferred<Unit>()
        val network = HttpClient(MockEngine) {
            install(ContentNegotiation) { json(TestJson) }
            installPixivApiResponseValidation()
            engine {
                addHandler {
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            fixture.seed("8404")
            var result: ShieldAiPreferenceLoad? = null
            var caught: Throwable? = null
            val job = scope.launch {
                try {
                    result = loadShieldAiPreference(fixture.accounts(), UserRepository(network, com.perol.pixez.shared.data.cache.IllustMemoryCache()))
                } catch (error: Throwable) {
                    caught = error
                    throw error
                }
            }
            withTimeout(5000) { started.await() }
            job.cancelAndJoin()
            assertTrue(caught is CancellationException)
            assertNull(result)
        } finally {
            scope.cancel()
            network.close()
            fixture.close()
        }
    }
}
