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
import com.perol.pixez.shared.network.AuthExpirySignal
import com.perol.pixez.shared.network.AuthTokenStorage
import com.perol.pixez.shared.network.DefaultOAuthClient
import io.ktor.client.HttpClient
import kotlin.test.assertEquals
import kotlin.test.assertIs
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

class GuideAccountCheckTest {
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

        suspend fun seed(userId: String) { storage.saveAccount(response(userId)) }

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

        fun close() {
            client.close()
            driver.close()
        }
    }

    @Test
    fun emptyAccountStorageIsAGenuineLoggedOutResult() = runBlocking {
        val fixture = Fixture()
        try {
            val loaded = assertIs<GuideAccountCheck.Loaded>(checkGuideAccount(fixture.repository()))
            assertEquals(null, loaded.account)
        } finally { fixture.close() }
    }

    @Test
    fun storedAccountIsReportedAsStillLoggedIn() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("9101")
            val loaded = assertIs<GuideAccountCheck.Loaded>(checkGuideAccount(fixture.repository()))
            assertEquals("9101", loaded.account?.userId)
            assertTrue(loaded.account?.hasCredentials == true)
        } finally { fixture.close() }
    }

    @Test
    fun accountStorageFailureIsNotMisreportedAsLoggedOut() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("9202")
            val failingStorage = object : AuthTokenStorage by fixture.storage {
                override suspend fun getCurrentAccount(): StoredAccount? =
                    throw IllegalStateException("simulated account read failure")
            }
            val failed = assertIs<GuideAccountCheck.Failed>(checkGuideAccount(fixture.repository(failingStorage)))
            assertTrue(failed.error is IllegalStateException)
        } finally { fixture.close() }
    }

    @Test
    fun cancellationDuringAccountCheckPropagates() = runBlocking {
        val fixture = Fixture()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gatedStorage = object : AuthTokenStorage by fixture.storage {
            override suspend fun getCurrentAccount(): StoredAccount? {
                started.complete(Unit)
                release.await()
                return fixture.storage.getCurrentAccount()
            }
        }
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            fixture.seed("9303")
            var caught: Throwable? = null
            val job = scope.launch {
                try { checkGuideAccount(fixture.repository(gatedStorage)) } catch (error: Throwable) { caught = error; throw error }
            }
            withTimeout(5000) { started.await() }
            job.cancel()
            release.complete(Unit)
            withTimeout(5000) { job.join() }
            assertTrue(caught is CancellationException)
        } finally {
            release.complete(Unit)
            scope.cancel()
            fixture.close()
        }
    }
}
