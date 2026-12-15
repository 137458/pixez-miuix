package com.perol.pixez.shared.ui.screens

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.task.TaskDatabase
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.data.repository.DownloadHistoryRepository
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.HISTORY_QUERY_LIMIT
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TempDirIllustSaver
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.i18n.EnStrings
import com.perol.pixez.shared.ui.i18n.FaStrings
import com.perol.pixez.shared.ui.i18n.ZhCnStrings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DownloadTaskActionsTest {
    @get:Rule val folder = TemporaryFolder()
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { TaskDatabase.Schema.create(it) }
    private val history = DownloadHistoryRepository(driver)
    private val started = CompletableDeferred<Unit>()
    private val engine = MockEngine { request ->
        when (request.url.encodedPath) {
            "/wait.jpg" -> {
                started.complete(Unit)
                awaitCancellation()
            }
            "/bad.jpg" -> respond("failed", HttpStatusCode.NotFound)
            else -> respond(byteArrayOf(1, 2, 3))
        }
    }
    private val client = HttpClient(engine)
    private val downloads by lazy {
        DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(folder.root),
            historyRepository = history,
            settingsRepository = SettingsRepository(InMemorySettings()).apply { storePath = folder.root.absolutePath },
        )
    }

    @After
    fun tearDown() {
        client.close()
        engine.close()
        driver.close()
    }

    private suspend fun save(name: String, status: DownloadStatus = DownloadStatus.Failed) =
        history.saveTask(
            DownloadTaskHistory(
                id = 0, illustId = 42, pageIndex = 0, title = name, userName = "artist",
                remoteUrl = "https://i.pximg.net/$name.jpg", fileName = "$name.jpg", status = status,
            ),
        )

    @Test
    fun `filter applies before the display limit even with newer nonmatching tasks`() = runBlocking {
        val failed = save("failed")
        val pending = save("pending", DownloadStatus.Pending)
        val active = save("active", DownloadStatus.Downloading)
        repeat(HISTORY_QUERY_LIMIT.toInt()) { save("new$it", DownloadStatus.Success) }
        assertEquals(listOf(failed.id), TaskFilter.Failed.loadTasks(history).map { it.id })
        assertEquals(listOf(active.id, pending.id), TaskFilter.Running.loadTasks(history).map { it.id })
        assertEquals(HISTORY_QUERY_LIMIT.toInt(), TaskFilter.All.loadTasks(history).size)
        assertEquals(TaskFilter.All.loadTasks(history), TaskFilter.Completed.loadTasks(history))
    }

    @Test
    fun `completed tab can find a task older than the failed tasks on the first page`() = runBlocking {
        val completed = save("complete", DownloadStatus.Success)
        repeat(HISTORY_QUERY_LIMIT.toInt()) { save("failed$it") }
        assertEquals(listOf(completed.id), TaskFilter.Completed.loadTasks(history).map { it.id })
        assertEquals(emptyList(), TaskFilter.Running.loadTasks(history))
    }

    @Test
    fun `history failures notify once and allow a subsequent retry`() = runBlocking {
        val task = save("failed")
        val messages = mutableListOf<ToastData>()
        driver.execute(null, "CREATE TRIGGER reject_delete BEFORE DELETE ON task BEGIN SELECT RAISE(ABORT, 'blocked'); END", 0)
        val deleted = runDownloadHistoryAction(ZhCnStrings.btnDelete, ZhCnStrings, messages::add) {
            history.deleteTask(task.id)
        }
        assertEquals(false, deleted)
        assertEquals(listOf(deleteError), messages)
        val cleared = runDownloadHistoryAction(EnStrings.actionClear, EnStrings, messages::add) { history.clearAll() }
        assertEquals(false, cleared)
        val clearError = ToastData(EnStrings.actionClear + EnStrings.failedSuffix + ": " + EnStrings.loadFailed, ToastType.Error)
        assertEquals(listOf(deleteError, clearError), messages)
        assertEquals(task.id, history.getAllTasks().single().id)
        driver.execute(null, "DROP TRIGGER reject_delete", 0)
        assertEquals(true, runDownloadHistoryAction(EnStrings.actionClear, EnStrings, messages::add) { history.clearAll() })
        assertEquals(emptyList(), history.getAllTasks())
        assertEquals(listOf(deleteError, clearError), messages)
    }

    @Test
    fun `successful empty queries give neutral messages`() = runBlocking {
        save("active", DownloadStatus.Downloading)
        assertEquals(ToastData(EnStrings.downloadTaskEmptyFailed), retryFailedDownloads(history, downloads, EnStrings))
        assertEquals(ToastData(FaStrings.downloadTaskEmptyCompleted), clearCompletedDownloads(history, FaStrings))
        assertEquals(DownloadStatus.Downloading, history.getAllTasks().single().status)
    }

    @Test
    fun `failed retry query reports an error without downloading`() = runBlocking {
        driver.execute(null, "DROP TABLE task", 0)
        val result = retryFailedDownloads(history, downloads, EnStrings)
        assertEquals(ToastData(EnStrings.downloadTaskRetryFailed.format(EnStrings.loadFailed), ToastType.Error), result)
        assertEquals(0, engine.requestHistory.size)
    }

    @Test
    fun `missing task table cannot be reported as no completed downloads`() = runBlocking {
        driver.execute(null, "DROP TABLE task", 0)
        assertEquals(deleteError, clearCompletedDownloads(history, ZhCnStrings))
    }

    private val deleteError = ToastData(
        ZhCnStrings.btnDelete + ZhCnStrings.failedSuffix + ": " + ZhCnStrings.loadFailed, ToastType.Error,
    )

    @Test
    fun `aborted delete preserves every row and reports failure`() = runBlocking {
        val first = save("a", DownloadStatus.Success)
        val second = save("b", DownloadStatus.Success)
        val third = save("c", DownloadStatus.Success)
        driver.execute(null, """
            CREATE TRIGGER reject_delete BEFORE DELETE ON task WHEN OLD.id = ${second.id}
            BEGIN SELECT RAISE(ABORT, 'blocked'); END
        """.trimIndent(), 0)
        val result = clearCompletedDownloads(history, ZhCnStrings)
        assertEquals(deleteError, result)
        assertEquals(listOf(third.id, second.id, first.id), history.getAllTasks().map { it.id })
    }

    @Test
    fun `clear completed spans the display limit and leaves other states untouched`() = runBlocking {
        val other = listOf(DownloadStatus.Pending, DownloadStatus.Downloading, DownloadStatus.Failed)
            .map { save(it.name, it).id }
        repeat(HISTORY_QUERY_LIMIT.toInt() + 1) { save("image$it", DownloadStatus.Success) }
        assertEquals(ToastData(EnStrings.downloadTaskClearedCompleted, ToastType.Success), clearCompletedDownloads(history, EnStrings))
        assertEquals(other.reversed(), history.getAllTasks().map { it.id })
        assertEquals(ToastData(EnStrings.downloadTaskEmptyCompleted), clearCompletedDownloads(history, EnStrings))
    }

    @Test
    fun `retry continues after individual failure and keeps history ids`() = runBlocking {
        val good = save("good")
        val bad = save("bad")
        val result = retryFailedDownloads(history, downloads, EnStrings)
        assertEquals(ToastData("${EnStrings.downloadTaskRetrySuccess} (1), ${EnStrings.downloadTaskRetryFailed.format("1")}"), result)
        assertEquals(listOf(bad.id), history.getTasksByStatus(DownloadStatus.Failed).map { it.id })
        assertEquals(listOf(good.id), history.getTasksByStatus(DownloadStatus.Success).map { it.id })
    }

    @Test
    fun `batch retry reaches older tasks without repeatedly downloading failures`() = runBlocking {
        val oldest = save("good")
        // 不合法的文件地址会在网络请求前失败，模拟一整页仍需保留的失败记录。
        repeat(HISTORY_QUERY_LIMIT.toInt()) { index ->
            history.saveTask(oldest.copy(id = 0, remoteUrl = "invalid-$index", status = DownloadStatus.Failed))
        }
        val result = withTimeout(10_000) { retryFailedDownloads(history, downloads, EnStrings) }
        assertEquals(listOf(oldest.id), history.getTasksByStatus(DownloadStatus.Success).map { it.id })
        assertEquals(1, engine.requestHistory.size)
        val failed = EnStrings.downloadTaskRetryFailed.format(HISTORY_QUERY_LIMIT.toString())
        assertEquals(ToastData("${EnStrings.downloadTaskRetrySuccess} (1), $failed"), result)
    }

    @Test
    fun `cancelling batch aborts the remaining retries`() = runBlocking {
        save("later")
        save("wait")
        withTimeout(5_000) {
            val job = launch {
                assertFailsWith<CancellationException> { retryFailedDownloads(history, downloads, EnStrings) }
            }
            started.await()
            job.cancelAndJoin()
        }
        assertEquals(2, history.getTasksByStatus(DownloadStatus.Failed).size)
        assertEquals(0, history.getTasksByStatus(DownloadStatus.Success).size)
    }

    @Test
    fun `batch retry stays neutral when the only failed row belongs to an active retry`() = runBlocking {
        val waiting = save("wait")
        withTimeout(5_000) {
            val active = launch { assertFailsWith<CancellationException> { downloads.retry(waiting) } }
            started.await()
            // 失败/取消收尾时会先把历史状态写成 Failed，但活动重试仍占用到 finally 才释放。
            history.saveTask(waiting.copy(status = DownloadStatus.Failed))

            val result = retryFailedDownloads(history, downloads, EnStrings)

            assertEquals(ToastData(EnStrings.downloadTaskEmptyFailed), result)
            assertTrue(active.isActive, "批量重试不得取消或等待已在运行的重试")
            active.cancelAndJoin()
        }
        assertEquals(DownloadStatus.Failed, history.getAllTasks().single().status)
    }

    @Test
    fun `batch retry ignores an overlapping active task without hiding real successes or failures`() = runBlocking {
        val waiting = save("wait")
        val good = save("good")
        val bad = save("bad")
        withTimeout(5_000) {
            val active = launch { assertFailsWith<CancellationException> { downloads.retry(waiting) } }
            started.await()
            history.saveTask(waiting.copy(status = DownloadStatus.Failed))

            val result = retryFailedDownloads(history, downloads, EnStrings)

            assertEquals(
                ToastData("${EnStrings.downloadTaskRetrySuccess} (1), ${EnStrings.downloadTaskRetryFailed.format("1")}"),
                result,
            )
            assertEquals(listOf(good.id), history.getTasksByStatus(DownloadStatus.Success).map { it.id })
            assertEquals(setOf(bad.id, waiting.id), history.getTasksByStatus(DownloadStatus.Failed).map { it.id }.toSet())
            assertTrue(active.isActive, "重叠的批量重试不得干扰原有活动任务")
            active.cancelAndJoin()
        }
        assertEquals(DownloadStatus.Failed, history.getAllTasks().single { it.id == waiting.id }.status)
    }
}
