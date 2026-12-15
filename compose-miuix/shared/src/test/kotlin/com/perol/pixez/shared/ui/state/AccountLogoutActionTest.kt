package com.perol.pixez.shared.ui.state

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.local.SqlDelightAuthTokenStorage
import com.perol.pixez.shared.data.local.account.AccountDatabase
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.OAuthProfileImageUrls
import com.perol.pixez.shared.data.model.OAuthUser
import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.network.AuthExpirySignal
import com.perol.pixez.shared.network.AuthTokenStorage
import com.perol.pixez.shared.network.DefaultOAuthClient
import io.ktor.client.HttpClient
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class AccountLogoutActionTest {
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
        private val client = HttpClient()

        fun repository(tokens: AuthTokenStorage = storage) =
            AccountRepository(DefaultOAuthClient(client), tokens, client, SessionCache(), AuthExpirySignal())

        fun close() {
            client.close()
            driver.close()
        }
    }

    private fun response(userId: String) = AccountResponse(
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
    )

    @Test
    fun successfulLogoutClearsRealStorageAndNotifiesOnce() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.storage.saveAccount(response("7101"))
            val loggedOut = AtomicInteger()
            val failures = AtomicInteger()
            val handled = logoutAccount(
                fixture.repository(),
                onLoggedOut = { loggedOut.incrementAndGet() },
                onFailure = { failures.incrementAndGet() },
            )
            assertTrue(handled)
            assertEquals(1, loggedOut.get())
            assertEquals(0, failures.get())
            assertNull(fixture.storage.getCurrentAccount())
            assertTrue(fixture.storage.getAllAccounts().isEmpty())
        } finally { fixture.close() }
    }

    @Test
    fun failedLogoutReportsCauseWithoutClaimingLoggedOut() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.storage.saveAccount(response("7202"))
            val failingStorage = object : AuthTokenStorage by fixture.storage {
                override suspend fun clear() { throw IllegalStateException("simulated logout storage failure") }
            }
            val loggedOut = AtomicInteger()
            val failures = mutableListOf<Throwable>()
            val handled = logoutAccount(
                fixture.repository(failingStorage),
                onLoggedOut = { loggedOut.incrementAndGet() },
                onFailure = { failures += it },
            )
            assertFalse(handled)
            assertEquals(0, loggedOut.get())
            assertEquals(1, failures.size)
            assertTrue(failures.single() is IllegalStateException)
            assertEquals("7202", fixture.storage.getCurrentAccount()?.user_id)
            assertEquals(listOf("7202"), fixture.storage.getAllAccounts().map { it.user_id })
        } finally { fixture.close() }
    }

    @Test
    fun cancellationDuringLogoutPropagatesWithoutSuccessFeedback() = runBlocking {
        val fixture = Fixture()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gatedStorage = object : AuthTokenStorage by fixture.storage {
            override suspend fun clear() {
                started.complete(Unit)
                release.await()
                fixture.storage.clear()
            }
        }
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            fixture.storage.saveAccount(response("7303"))
            val loggedOut = AtomicInteger()
            val failures = AtomicInteger()
            var caught: Throwable? = null
            val job = scope.launch {
                try {
                    logoutAccount(fixture.repository(gatedStorage), { loggedOut.incrementAndGet() }, { failures.incrementAndGet() })
                } catch (error: Throwable) {
                    caught = error
                    throw error
                }
            }
            withTimeout(5000) { started.await() }
            job.cancel()
            release.complete(Unit)
            withTimeout(5000) { job.join() }
            assertTrue(caught is CancellationException)
            assertEquals(0, loggedOut.get())
            assertEquals(0, failures.get())
        } finally {
            release.complete(Unit)
            scope.cancel()
            fixture.close()
        }
    }
}
