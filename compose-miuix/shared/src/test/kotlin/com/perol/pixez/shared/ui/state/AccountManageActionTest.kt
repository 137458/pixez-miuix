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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

class AccountManageActionTest {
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

        suspend fun seed(vararg ids: String) { ids.forEach { storage.saveAccount(response(it)) } }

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
    fun switchingPersistsTheSelectedAccountAndSucceeds() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("8101", "8102")
            val failures = mutableListOf<Throwable>()
            val handled = runAccountManageAction("切换账号失败", { failures += it }) {
                fixture.repository().switchAccount("8101")
            }
            assertTrue(handled)
            assertTrue(failures.isEmpty())
            assertEquals("8101", fixture.storage.getCurrentAccount()?.user_id)
            assertEquals(setOf("8101", "8102"), fixture.storage.getAllAccounts().map { it.user_id }.toSet())
        } finally { fixture.close() }
    }

    @Test
    fun failedSwitchReportsTheCauseAndKeepsTheOriginalAccount() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("8201", "8202")
            val failingStorage = object : AuthTokenStorage by fixture.storage {
                override suspend fun switchAccount(userId: String): StoredAccount =
                    throw IllegalStateException("simulated account switch failure")
            }
            val failures = mutableListOf<Throwable>()
            val handled = runAccountManageAction("切换账号失败", { failures += it }) {
                fixture.repository(failingStorage).switchAccount("8201")
            }
            assertFalse(handled)
            assertEquals(1, failures.size)
            assertTrue(failures.single() is IllegalStateException)
            assertEquals("8202", fixture.storage.getCurrentAccount()?.user_id)
            assertEquals(setOf("8201", "8202"), fixture.storage.getAllAccounts().map { it.user_id }.toSet())
        } finally { fixture.close() }
    }

    @Test
    fun deletionRemovesTheAccountAndPersistsTheFallback() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("8301", "8302")
            val failures = mutableListOf<Throwable>()
            val handled = runAccountManageAction("移除账号失败", { failures += it }) {
                fixture.repository().deleteAccount("8302")
            }
            assertTrue(handled)
            assertTrue(failures.isEmpty())
            assertEquals("8301", fixture.storage.getCurrentAccount()?.user_id)
            assertEquals(listOf("8301"), fixture.storage.getAllAccounts().map { it.user_id })
        } finally { fixture.close() }
    }

    @Test
    fun failedDeletionReportsTheCauseAndKeepsEveryAccount() = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed("8401", "8402")
            val failingStorage = object : AuthTokenStorage by fixture.storage {
                override suspend fun deleteAccount(userId: String) {
                    throw IllegalStateException("simulated account deletion failure")
                }
            }
            val failures = mutableListOf<Throwable>()
            val handled = runAccountManageAction("移除账号失败", { failures += it }) {
                fixture.repository(failingStorage).deleteAccount("8401")
            }
            assertFalse(handled)
            assertEquals(1, failures.size)
            assertTrue(failures.single() is IllegalStateException)
            assertEquals("8402", fixture.storage.getCurrentAccount()?.user_id)
            assertEquals(setOf("8401", "8402"), fixture.storage.getAllAccounts().map { it.user_id }.toSet())
        } finally { fixture.close() }
    }

    @Test
    fun cancellationDuringSwitchPropagatesWithoutSuccessOrFailureFeedback() = runBlocking {
        val fixture = Fixture()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gatedStorage = object : AuthTokenStorage by fixture.storage {
            override suspend fun switchAccount(userId: String): StoredAccount {
                started.complete(Unit)
                release.await()
                return fixture.storage.switchAccount(userId)
            }
        }
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            fixture.seed("8501", "8502")
            val failures = AtomicInteger()
            var caught: Throwable? = null
            val job = scope.launch {
                try {
                    runAccountManageAction("切换账号失败", { failures.incrementAndGet() }) {
                        fixture.repository(gatedStorage).switchAccount("8501")
                    }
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
            assertEquals(0, failures.get())
        } finally {
            release.complete(Unit)
            scope.cancel()
            fixture.close()
        }
    }
}
