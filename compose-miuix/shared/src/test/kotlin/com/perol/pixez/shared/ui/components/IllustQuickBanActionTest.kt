package com.perol.pixez.shared.ui.components

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.banillustid.BanIllustIdDatabase
import com.perol.pixez.shared.data.local.bantag.BanTagDatabase
import com.perol.pixez.shared.data.local.banuserid.BanUserIdDatabase
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IllustQuickBanActionTest {
    private val drivers = mutableListOf<JdbcSqliteDriver>()

    private fun newRepositories(): Pair<BanRepository, JdbcSqliteDriver> {
        val illustDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val userDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val tagDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        drivers += listOf(illustDriver, userDriver, tagDriver)
        BanIllustIdDatabase.Schema.create(illustDriver)
        BanUserIdDatabase.Schema.create(userDriver)
        BanTagDatabase.Schema.create(tagDriver)
        return BanRepository(illustDriver, userDriver, tagDriver) to illustDriver
    }

    @After
    fun closeDrivers() {
        drivers.forEach { runCatching { it.close() } }
    }

    @Test
    fun `successful quick ban stores the work and advances filter version once`() = runBlocking {
        val (repository, _) = newRepositories()
        val settings = SettingsRepository(InMemorySettings())
        val versionBefore = settings.filterChangeVersion.value
        val failures = mutableListOf<Throwable>()

        val completed = banIllustFromQuickAction(
            illustId = 7301L,
            illustName = "Quick block stored",
            banRepository = repository,
            settingsRepository = settings,
        ) { failures += it }

        assertTrue(completed)
        assertEquals(listOf(7301L), repository.getBannedIllustIds().toList())
        assertEquals(versionBefore + 1, settings.filterChangeVersion.value)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun `failed quick ban reports the ordinary error without advancing filter state`() = runBlocking {
        val (repository, illustDriver) = newRepositories()
        val settings = SettingsRepository(InMemorySettings())
        val versionBefore = settings.filterChangeVersion.value
        val failures = mutableListOf<Throwable>()
        illustDriver.close()

        val completed = banIllustFromQuickAction(
            illustId = 8402L,
            illustName = "Quick block failed",
            banRepository = repository,
            settingsRepository = settings,
        ) { failures += it }

        assertFalse(completed)
        assertEquals(1, failures.size)
        assertFalse(failures.single() is CancellationException)
        assertEquals(versionBefore, settings.filterChangeVersion.value)
    }
}
