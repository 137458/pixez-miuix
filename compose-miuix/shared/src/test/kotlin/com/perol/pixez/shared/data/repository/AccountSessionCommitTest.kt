package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.local.SqlDelightAuthTokenStorage
import com.perol.pixez.shared.data.local.account.AccountDatabase
import com.perol.pixez.shared.data.model.Account
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.OAuthProfileImageUrls
import com.perol.pixez.shared.data.model.OAuthUser
import com.perol.pixez.shared.network.AuthExpiredException
import com.perol.pixez.shared.network.AuthExpirySignal
import com.perol.pixez.shared.network.DefaultOAuthClient
import com.perol.pixez.shared.network.PixivApiException
import com.perol.pixez.shared.network.TokenRefreshPlugin
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountSessionCommitTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { AccountDatabase.Schema.create(it) }
    private var active: String? = null
    private var afterWrite: (() -> Unit)? = null
    private val storage = SqlDelightAuthTokenStorage(
        driver,
        getActiveUserId = { active },
        setActiveUserId = { active = it; afterWrite?.invoke() },
        encryptFn = { it },
        decryptFn = { it },
    )
    private val sessionCache = SessionCache()
    private val signal = AuthExpirySignal()
    private val started = CompletableDeferred<Unit>()
    private val finish = CompletableDeferred<Unit>()
    private var rejected = false
    private val client = HttpClient(MockEngine) {
        install(ContentNegotiation) { json() }
        engine {
            addHandler {
                val refresh = started.complete(Unit)
                if (refresh) {
                    finish.await()
                    if (rejected) throw PixivApiException(400, "invalid_grant")
                }
                val prefix = if (refresh) "older" else "new"
                respond(
                    Json.encodeToString(Account(response("1", "$prefix-access", "$prefix-refresh"))),
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
    }
    private val repository = AccountRepository(DefaultOAuthClient(client), storage, client, sessionCache, signal)

    @After
    fun tearDown() {
        TokenRefreshPlugin.resetRefreshBreaker()
        client.close()
        driver.close()
    }

    private fun response(userId: String, accessToken: String = "at-$userId", refreshToken: String = "rt-$userId") =
        AccountResponse(
            accessToken = accessToken,
            expiresIn = 3600,
            tokenType = "bearer",
            scope = "",
            refreshToken = refreshToken,
            user = OAuthUser(
                profileImageUrls = OAuthProfileImageUrls(px16x16 = "a", px50x50 = "b", px170x170 = "c"),
                id = userId,
                name = "user-$userId",
                account = "acc-$userId",
                mailAddress = "m@$userId",
                isPremium = false,
                xRestrict = 0,
                isMailAuthorized = true,
            ),
        )

    @Test
    fun `switch publishes the committed account if the caller leaves during persistence`() =
        cancelDuringChange("1") { repository.switchAccount("1") }

    @Test
    fun `logout publishes the empty account if the caller leaves during persistence`() =
        cancelDuringChange(null) { repository.logout() }

    @Test
    fun `deleting the active account still publishes the fallback after cancellation`() =
        cancelDuringChange("1") { repository.deleteAccount("2") }

    @Test
    fun `login publishes the new account when cancelled during persistence`() {
        finish.complete(Unit)
        cancelDuringChange("1") { repository.loginWithToken("fixture") }
    }

    @Test
    fun `late successful startup refresh cannot replace a new login`() =
        loginDuringRefresh(startup = true, reject = false)

    @Test
    fun `late rejected startup refresh cannot expire a new login`() =
        loginDuringRefresh(startup = true, reject = true)

    @Test
    fun `late successful API refresh cannot replace a new login`() =
        loginDuringRefresh(startup = false, reject = false)

    @Test
    fun `late rejected API refresh cannot expire a new login`() =
        loginDuringRefresh(startup = false, reject = true)

    @Test
    fun `late API rejection after switching expires only the original account without a prompt`() =
        duringRefresh(startup = false, reject = true, withFallback = true) { old, sent ->
            repository.switchAccount("2")
            finish.complete(Unit)
            val failure = assertFailsWith<AuthExpiredException> { old.await() }
            assertEquals("1", failure.userId)
            val original = storage.getAllAccounts().single { it.user_id == "1" }
            assertEquals("", original.access_token)
            assertEquals("rt-1", original.refresh_token)
            assertEquals(listOf<String?>("Bearer old-access"), sent)
            assertFallbackIntact()
        }

    @Test
    fun `late startup success after deletion leaves the fallback intact`() =
        deleteDuringRefresh(startup = true, reject = false)

    @Test
    fun `late startup rejection after deletion leaves the fallback intact`() =
        deleteDuringRefresh(startup = true, reject = true)

    @Test
    fun `late API success after deletion cannot replay as the fallback`() =
        deleteDuringRefresh(startup = false, reject = false)

    @Test
    fun `late API rejection after deletion cannot expire the fallback`() =
        deleteDuringRefresh(startup = false, reject = true)

    @Test
    fun `late API success cannot replay after deleting and recreating the same account`() =
        recreateDuringRefresh(reject = false)

    @Test
    fun `late API rejection cannot replay after deleting and recreating the same account`() =
        recreateDuringRefresh(reject = true)

    @Test
    fun `a delayed 401 cannot retry with a recreated account even if the user ID matches`() = runBlocking {
        storage.saveAccount(response("1", "old-access"))
        val sent = mutableListOf<String?>()
        apiClient(sent) {
            repository.deleteAccount("1")
            storage.saveAccount(response("1", "new-access", "new-refresh"))
        }.use { api ->
            withTimeout(5_000) {
                assertFailsWith<CancellationException> { api.get("/v1/illust/detail") }
                assertEquals(listOf<String?>("Bearer old-access"), sent)
                assertFalse(started.isCompleted)
                assertEquals("new-access", storage.getCurrentAccount()?.access_token)
            }
        }
    }

    @Test
    fun `finishing a previous restore cannot clear the next restore in progress`() = runBlocking {
        storage.saveAccount(response("1", "", ""))
        withTimeout(5_000) {
            val expiry = async(start = CoroutineStart.UNDISPATCHED) { repository.authExpiredFlow.first() }
            val first = launch(Dispatchers.Default) { repository.refreshSessionState() }
            assertEquals("1", expiry.await().userId)
            storage.saveAccount(response("1", ""))
            val next = launch { repository.refreshSessionState() }
            started.await()
            first.join()
            assertEquals(true, repository.isRefreshingSession.value)
            finish.complete(Unit)
            next.join()
            assertEquals(false, repository.isRefreshingSession.value)
        }
    }

    @Test
    fun `cancelling a queued restore keeps the active restore visible`() = runBlocking {
        storage.saveAccount(response("1", ""))
        withTimeout(5_000) {
            val activeRestore = launch { repository.refreshSessionState() }
            started.await()
            val queued = launch(start = CoroutineStart.UNDISPATCHED) { repository.refreshSessionState() }
            queued.cancelAndJoin()
            assertTrue(repository.isRefreshingSession.value)
            finish.complete(Unit)
            activeRestore.join()
            assertFalse(repository.isRefreshingSession.value)
        }
    }

    @Test
    fun `logout while API refresh is pending discards the obsolete request`() = runBlocking {
        storage.saveAccount(response("1", "old-access"))
        val sent = mutableListOf<String?>()
        apiClient(sent).use { api ->
            withTimeout(5_000) {
                val old = async { api.get("/v1/illust/detail") }
                started.await()
                repository.logout()
                finish.complete(Unit)
                assertFailsWith<CancellationException> { old.await() }
                assertEquals(listOf<String?>("Bearer old-access"), sent)
                assertEquals(emptyList(), storage.getAllAccounts())
                assertFalse(TokenRefreshPlugin.isRefreshBreakerActive("1"))
            }
        }
    }

    private fun apiClient(
        sent: MutableList<String?>,
        beforeUnauthorized: suspend () -> Unit = {},
    ) = HttpClient(MockEngine) {
        install(TokenRefreshPlugin) {
            tokenStorage = storage
            oAuthClient = DefaultOAuthClient(client)
            authExpirySignal = signal
        }
        engine {
            addHandler { request ->
                val authorization = request.headers[HttpHeaders.Authorization]
                sent.add(authorization)
                if (authorization == "Bearer old-access") {
                    beforeUnauthorized()
                    respond("invalid_grant", HttpStatusCode.Unauthorized)
                } else {
                    respond("ok")
                }
            }
        }
    }

    private suspend fun assertFallbackIntact() {
        assertEquals("2", repository.cachedCurrentAccount()?.userId)
        val fallback = storage.getCurrentAccount()
        assertEquals("2", fallback?.user_id)
        assertEquals("at-2", fallback?.access_token)
        assertEquals("rt-2", fallback?.refresh_token)
        assertFalse(TokenRefreshPlugin.isRefreshBreakerActive("2"))
    }

    private fun deleteDuringRefresh(startup: Boolean, reject: Boolean) =
        duringRefresh(startup, reject, withFallback = true) { old, sent ->
            repository.deleteAccount("1")
            finish.complete(Unit)
            if (startup) {
                old.await()
                assertEquals(emptyList(), sent)
            } else {
                assertFailsWith<CancellationException> { old.await() }
                assertEquals(listOf<String?>("Bearer old-access"), sent)
            }
            assertEquals("2", storage.getAllAccounts().single().user_id)
            assertFalse(TokenRefreshPlugin.isRefreshBreakerActive("1"))
            assertFallbackIntact()
        }

    private fun recreateDuringRefresh(reject: Boolean) =
        duringRefresh(startup = false, reject = reject) { old, sent ->
            repository.deleteAccount("1")
            repository.loginWithToken("another-login")
            finish.complete(Unit)
            assertFailsWith<CancellationException> { old.await() }
            assertEquals(listOf<String?>("Bearer old-access"), sent)
            assertEquals("new-access", storage.getCurrentAccount()?.access_token)
            assertEquals("new-refresh", storage.getAllAccounts().single().refresh_token)
            assertEquals("new-access", repository.cachedCurrentAccount()?.accessToken)
            assertFalse(TokenRefreshPlugin.isRefreshBreakerActive("1"))
        }

    private fun loginDuringRefresh(startup: Boolean, reject: Boolean) =
        duringRefresh(startup, reject) { old, sent ->
            repository.loginWithToken("another-login")
            assertEquals("new-access", storage.getCurrentAccount()?.access_token)
            finish.complete(Unit)
            old.await()
            yield()
            assertEquals("new-access", storage.getCurrentAccount()?.access_token)
            assertEquals("new-refresh", storage.getAllAccounts().single().refresh_token)
            assertEquals("new-access", repository.cachedCurrentAccount()?.accessToken)
            assertFalse(TokenRefreshPlugin.isRefreshBreakerActive("1"))
            if (!startup) assertEquals(listOf<String?>("Bearer old-access", "Bearer new-access"), sent)
        }

    private fun duringRefresh(
        startup: Boolean,
        reject: Boolean,
        withFallback: Boolean = false,
        verify: suspend (Deferred<Unit>, List<String?>) -> Unit,
    ) = runBlocking {
        TokenRefreshPlugin.resetRefreshBreaker()
        rejected = reject
        if (withFallback) storage.saveAccount(response("2"))
        storage.saveAccount(response("1", if (startup) "" else "old-access"))
        val expired = mutableListOf<String>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            repository.authExpiredFlow.collect { expired.add(it.userId) }
        }
        val sent = mutableListOf<String?>()
        val api = apiClient(sent)
        try {
            withTimeout(5_000) {
                supervisorScope {
                    val old = async<Unit> {
                        if (startup) {
                            repository.refreshSessionState()
                        } else {
                            api.get("/v1/illust/detail")
                        }
                    }
                    started.await()
                    verify(old, sent)
                }
                yield()
                assertEquals(emptyList(), expired)
            }
        } finally {
            observer.cancelAndJoin()
            api.close()
        }
    }

    private fun cancelDuringChange(expected: String?, change: suspend () -> Unit) = runBlocking {
        storage.saveAccount(response("1"))
        storage.saveAccount(response("2"))
        assertEquals("2", repository.currentAccount()?.userId)
        var invalidations = 0
        sessionCache.register { invalidations++ }
        val events = mutableListOf<String?>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            repository.loginEventFlow.collect { events.add(repository.cachedCurrentAccount()?.userId) }
        }
        try {
            withTimeout(5_000) {
                val operation = launch(start = CoroutineStart.LAZY) {
                    assertFailsWith<CancellationException> { change() }
                }
                // 在真实 SQLite 写入之后、IO 调度器交还结果之前取消页面作用域。
                afterWrite = { operation.cancel() }
                operation.join()
                assertTrue(operation.isCancelled)
                yield()
                assertEquals(expected, active)
                assertEquals(expected, storage.getCurrentAccount()?.user_id)
                assertEquals(expected, repository.cachedCurrentAccount()?.userId)
                assertEquals(1, invalidations)
                assertEquals(listOf(expected), events)
            }
        } finally {
            observer.cancelAndJoin()
        }
    }

    @Test
    fun `already cancelled caller cannot start an account change`() = runBlocking {
        storage.saveAccount(response("1"))
        val finished = CompletableDeferred<Unit>()
        val operation = launch {
            coroutineContext[Job]!!.cancel()
            assertFailsWith<CancellationException> { repository.logout() }
            finished.complete(Unit)
        }
        operation.join()
        assertTrue(finished.isCompleted)
        assertEquals("1", storage.getCurrentAccount()?.user_id)
    }
}
