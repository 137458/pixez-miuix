package com.perol.pixez.shared.ui.state

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.banillustid.BanIllustIdDatabase
import com.perol.pixez.shared.data.local.bantag.BanTagDatabase
import com.perol.pixez.shared.data.local.banuserid.BanUserIdDatabase
import com.perol.pixez.shared.data.repository.BanRepository
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 屏蔽列表刷新使用真实 SQLDelight SQLite 与 [BanRepository]；
 * 仅包装驱动以确定性挂起指定查询或注入数据库读取失败。
 */
class ShieldBansStateTest {
    private lateinit var illustDriver: JdbcSqliteDriver
    private lateinit var userDriver: GateableSqlDriver
    private lateinit var tagDriver: GateableSqlDriver
    private lateinit var repository: BanRepository

    @Before
    fun setUp() {
        illustDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        userDriver = GateableSqlDriver(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY))
        tagDriver = GateableSqlDriver(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY))
        BanIllustIdDatabase.Schema.create(illustDriver)
        BanUserIdDatabase.Schema.create(userDriver)
        BanTagDatabase.Schema.create(tagDriver)
        repository = BanRepository(illustDriver, userDriver, tagDriver)
    }

    @After
    fun tearDown() {
        userDriver.releaseFirstUserRead.complete(Unit)
        illustDriver.close()
        userDriver.close()
        tagDriver.close()
    }

    @Test
    fun `older refresh cannot restore a deleted ban tag after a newer snapshot`() = runBlocking {
        repository.insertBanTag("Kept", "")
        repository.insertBanTag("Obsolete", "")
        val obsolete = repository.getAllBanTags().first { it.name == "Obsolete" }
        val errors = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val state = ShieldBansState(scope, repository, errors::add)
        userDriver.blockFirstUserRead = true
        try {
            state.refresh()
            withTimeout(5_000) { userDriver.firstUserReadEntered.await() }
            repository.deleteBanTag(obsolete.id)
            state.refresh()
            awaitCondition("删除后的最新快照应先显示") { state.banTags.map { it.name } == listOf("Kept") }
            userDriver.releaseFirstUserRead.complete(Unit)
            withTimeout(5_000) { scope.coroutineContext[Job]!!.children.forEach { it.join() } }
            assertEquals(listOf("Kept"), state.banTags.map { it.name })
            assertFalse(state.isLoading)
            assertTrue(errors.isEmpty())
        } finally {
            userDriver.releaseFirstUserRead.complete(Unit)
            scope.cancel()
        }
    }

    @Test
    fun `failed refresh reports cause, preserves last snapshot and recovers on retry`() = runBlocking {
        repository.insertBanTag("Alpha", "")
        repository.insertBanTag("Beta", "")
        val errors = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val state = ShieldBansState(scope, repository, errors::add)
        try {
            state.refresh()
            awaitCondition("首次读取应加载两个标签") { !state.isLoading && state.banTags.map { it.name } == listOf("Alpha", "Beta") }
            // 同名替换使仓库标签缓存失效，下一次刷新必须真实读取已注入失败的驱动。
            repository.insertBanTag("Alpha", "")
            tagDriver.failNextTagRead = true
            state.refresh()
            awaitCondition("读取失败应回调一次错误并结束加载") { errors.size == 1 && !state.isLoading }
            assertEquals("simulated ban tag read failure", errors.single().message)
            assertEquals(listOf("Alpha", "Beta"), state.banTags.map { it.name })
            repository.insertBanTag("Gamma", "")
            state.refresh()
            awaitCondition("重试应读到最新标签") { !state.isLoading && state.banTags.map { it.name } == listOf("Alpha", "Beta", "Gamma") }
            assertEquals(1, errors.size)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `cancelling the owner scope stops a blocked refresh without reporting an error`() = runBlocking {
        repository.insertBanTag("Alpha", "")
        val errors = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val scopeJob = scope.coroutineContext[Job]!!
        val state = ShieldBansState(scope, repository, errors::add)
        userDriver.blockFirstUserRead = true
        state.refresh()
        withTimeout(5_000) { userDriver.firstUserReadEntered.await() }
        assertTrue(state.isLoading)
        scope.cancel()
        userDriver.releaseFirstUserRead.complete(Unit)
        withTimeout(5_000) { scopeJob.join() }
        assertFalse(state.isLoading)
        assertTrue(state.banTags.isEmpty())
        assertEquals(0, errors.size)
    }

    private suspend fun awaitCondition(message: String, predicate: () -> Boolean) {
        withTimeout(5_000) {
            while (!predicate()) delay(5)
        }
        assertTrue(predicate(), message)
    }

    private class GateableSqlDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val firstUserReadEntered = CompletableDeferred<Unit>()
        val releaseFirstUserRead = CompletableDeferred<Unit>()
        private val userReadCount = AtomicInteger()

        @Volatile
        var blockFirstUserRead: Boolean = false

        @Volatile
        var failNextTagRead: Boolean = false

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            if (sql.contains("FROM bantag", ignoreCase = true) && failNextTagRead) {
                failNextTagRead = false
                throw IllegalStateException("simulated ban tag read failure")
            }
            if (blockFirstUserRead && sql.contains("FROM banuserid", ignoreCase = true) && userReadCount.incrementAndGet() == 1) {
                firstUserReadEntered.complete(Unit)
                runBlocking { releaseFirstUserRead.await() }
            }
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }
    }
}
