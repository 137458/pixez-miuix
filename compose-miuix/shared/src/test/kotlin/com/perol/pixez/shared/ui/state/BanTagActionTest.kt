package com.perol.pixez.shared.ui.state

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.banillustid.BanIllustIdDatabase
import com.perol.pixez.shared.data.local.bantag.BanTagDatabase
import com.perol.pixez.shared.data.local.banuserid.BanUserIdDatabase
import com.perol.pixez.shared.data.model.IllustTag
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

class BanTagActionTest {
    private val drivers = mutableListOf<JdbcSqliteDriver>()

    private fun newRepositories(): Pair<BanRepository, JdbcSqliteDriver> {
        val illustDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val userDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val tagDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        drivers += listOf(illustDriver, userDriver, tagDriver)
        BanIllustIdDatabase.Schema.create(illustDriver)
        BanUserIdDatabase.Schema.create(userDriver)
        BanTagDatabase.Schema.create(tagDriver)
        return BanRepository(illustDriver, userDriver, tagDriver) to tagDriver
    }

    @After
    fun closeDrivers() {
        drivers.forEach { runCatching { it.close() } }
    }

    @Test
    fun `successful detail tag bans persist translated and original names and notify each change`() = runBlocking {
        val (repository, _) = newRepositories()
        val settings = SettingsRepository(InMemorySettings())
        val versionBefore = settings.filterChangeVersion.value
        val failures = mutableListOf<Throwable>()

        val translated = repository.insertBanTag(
            tag = IllustTag(name = "blue archive", translatedName = "蔚蓝档案"),
            settingsRepository = settings,
        ) { failures += it }
        val originalOnly = repository.insertBanTag(
            tag = IllustTag(name = "original only", translatedName = null),
            settingsRepository = settings,
        ) { failures += it }

        assertTrue(translated)
        assertTrue(originalOnly)
        assertEquals(
            listOf("blue archive" to "蔚蓝档案", "original only" to ""),
            repository.getAllBanTags().map { it.name to it.translateName },
        )
        assertEquals(versionBefore + 2, settings.filterChangeVersion.value)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun `failed detail tag ban reports the ordinary error without changing filter state`() = runBlocking {
        val (repository, tagDriver) = newRepositories()
        val settings = SettingsRepository(InMemorySettings())
        val versionBefore = settings.filterChangeVersion.value
        val failures = mutableListOf<Throwable>()
        tagDriver.close()

        val completed = repository.insertBanTag(
            tag = IllustTag(name = "unavailable tag", translatedName = "不可用标签"),
            settingsRepository = settings,
        ) { failures += it }

        assertFalse(completed)
        assertEquals(1, failures.size)
        assertFalse(failures.single() is CancellationException)
        assertEquals(versionBefore, settings.filterChangeVersion.value)
    }
}
