package com.perol.pixez.shared.ui.state

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.novelpersist.NovelPersistDatabase
import com.perol.pixez.shared.data.repository.NovelHistoryRepository
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 使用真实小说 SQLite 库驱动共享进度落库编排。 */
class NovelReadingProgressWriterTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repository: NovelHistoryRepository
    private lateinit var background: CoroutineScope
    private var now = 1_000L

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NovelPersistDatabase.Schema.create(driver)
        repository = NovelHistoryRepository(driver) { now++ }
        background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After
    fun tearDown() {
        background.cancel()
        driver.close()
    }

    private fun writer(novelId: Long = 42L): NovelReadingProgressWriter =
        NovelReadingProgressWriter(novelId, background, repository::saveReadingProgress)

    private suspend fun awaitBackgroundIdle() {
        withTimeout(5_000) {
            background.coroutineContext[Job]!!.children.toList().forEach { it.join() }
        }
    }

    @Test
    fun `pending debounce position is saved when reader leaves`() = runBlocking {
        val writer = writer()
        writer.markRestored()
        writer.record(blockIndex = 18, blockOffset = 347)
        // 滚动刚发生即离开页面：自动保存的防抖尚未到期，应由离场补偿落库。
        writer.flush(blockIndex = 18, blockOffset = 347)
        awaitBackgroundIdle()
        val saved = repository.getReadingProgress(42L)
        assertEquals(18, saved?.blockIndex)
        assertEquals(347, saved?.blockOffset)
    }

    @Test
    fun `exit before progress is restored cannot overwrite saved position`() = runBlocking {
        repository.saveReadingProgress(novelId = 7L, blockIndex = 12, blockOffset = 300)
        val writer = writer(novelId = 7L)
        writer.persistDebounced(blockIndex = 0, blockOffset = 0)
        writer.flush(blockIndex = 0, blockOffset = 0)
        // 给可能被错误启动的后台写入完成的机会。
        delay(100)
        val saved = repository.getReadingProgress(7L)
        assertEquals(12, saved?.blockIndex)
        assertEquals(300, saved?.blockOffset)
    }

    @Test
    fun `restored reader saves latest observed position across debounce rounds`() = runBlocking {
        val writer = writer(novelId = 99L)
        writer.markRestored()
        writer.record(blockIndex = 3, blockOffset = 25)
        writer.persistDebounced(blockIndex = 3, blockOffset = 25)
        assertEquals(3, repository.getReadingProgress(99L)?.blockIndex)
        writer.record(blockIndex = 8, blockOffset = 111)
        writer.persistDebounced(blockIndex = 8, blockOffset = 111)
        val saved = repository.getReadingProgress(99L)
        assertEquals(8, saved?.blockIndex)
        assertEquals(111, saved?.blockOffset)
        assertNull(repository.getReadingProgress(100L))
    }

    @Test
    fun `late in-flight autosave cannot overwrite newer position flushed on exit`() = runBlocking {
        val firstWriteEntered = CompletableDeferred<Unit>()
        val releaseFirstWrite = CompletableDeferred<Unit>()
        val writes = AtomicInteger()
        val writer = NovelReadingProgressWriter(77L, background) { novelId, index, offset ->
            if (writes.incrementAndGet() == 1) {
                firstWriteEntered.complete(Unit)
                releaseFirstWrite.await()
            }
            repository.saveReadingProgress(novelId, index, offset)
        }
        writer.markRestored()
        writer.record(blockIndex = 2, blockOffset = 100)
        val autosave = launch(Dispatchers.Default) {
            writer.persistDebounced(blockIndex = 2, blockOffset = 100)
        }
        withTimeout(5_000) { firstWriteEntered.await() }
        writer.record(blockIndex = 6, blockOffset = 640)
        writer.flush(blockIndex = 6, blockOffset = 640)
        releaseFirstWrite.complete(Unit)
        withTimeout(5_000) { autosave.join() }
        awaitBackgroundIdle()
        val saved = repository.getReadingProgress(77L)
        assertEquals(6, saved?.blockIndex)
        assertEquals(640, saved?.blockOffset)
    }
}
