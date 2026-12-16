package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.task.TaskDatabase
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.recoverInterruptedDownloadTasks
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadCompletionJournalTest {

    private lateinit var tempDir: File
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var historyRepository: DownloadHistoryRepository

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("pixez_completion_journal").toFile()
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        TaskDatabase.Schema.create(driver)
        historyRepository = DownloadHistoryRepository(driver)
    }

    @After
    fun tearDown() {
        driver.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `单条历史回放失败时保留日志并继续对账其他任务`() = runBlocking {
        val pending = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val unrelated = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val journal = DownloadCompletionJournal(tempDir)
        journal.recordCompletedTask(pending.copy(status = DownloadStatus.Success))
        driver.execute(
            null,
            "CREATE TRIGGER reject_completion_replay BEFORE UPDATE OF status ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated completion replay failure'); END",
            0,
        )

        recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))

        val rows = historyRepository.getAllTasks()
        assertEquals(DownloadStatus.Downloading, rows.single { it.id == pending.id }.status)
        assertEquals(DownloadStatus.Failed, rows.single { it.id == unrelated.id }.status)
        assertEquals(1, tempDir.listFiles()?.count { it.name.endsWith(".completion") } ?: 0)
    }

    @Test
    fun `用户删除历史后回放不会重新插入记录`() = runBlocking {
        val pending = historyRepository.saveTask(task(DownloadStatus.Downloading))
        DownloadCompletionJournal(tempDir).recordCompletedTask(pending.copy(status = DownloadStatus.Success))
        historyRepository.deleteTask(pending.id)

        recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))

        assertTrue(historyRepository.getAllTasks().isEmpty(), "已删除历史不得被成功日志复活")
        assertTrue(tempDir.listFiles().orEmpty().isEmpty(), "确认原记录已删除后应消费其成功日志")
    }

    @Test
    fun `原子替换前留下的临时日志可以恢复成功状态`() = runBlocking {
        val pending = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val journal = DownloadCompletionJournal(tempDir)
        journal.recordCompletedTask(pending.copy(status = DownloadStatus.Success))
        val committedFile = File(tempDir, "${pending.id}.completion")
        val interruptedFile = File(tempDir, "${pending.id}.interrupted.pending")
        Files.move(committedFile.toPath(), interruptedFile.toPath())

        recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))

        assertEquals(DownloadStatus.Success, historyRepository.getAllTasks().single().status)
        assertTrue(tempDir.listFiles().orEmpty().isEmpty(), "临时日志回放成功后应被清理")
    }

    @Test
    fun `损坏日志保留且只阻止对应中断任务被误标失败`() = runBlocking {
        val pending = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val unrelated = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val brokenLog = File(tempDir, "${pending.id}.completion")
        brokenLog.writeBytes(byteArrayOf(0, 1, 2, 3))

        recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))

        assertTrue(brokenLog.exists(), "损坏日志不得被静默删除")
        val rows = historyRepository.getAllTasks()
        assertEquals(DownloadStatus.Downloading, rows.single { it.id == pending.id }.status)
        assertEquals(DownloadStatus.Failed, rows.single { it.id == unrelated.id }.status)
    }

    @Test
    fun `日志文件名与内容 ID 不一致时保护未知目标但继续回放其余日志`() = runBlocking {
        val embeddedTarget = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val filenameTarget = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val validTarget = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val journal = DownloadCompletionJournal(tempDir)
        journal.recordCompletedTask(embeddedTarget.copy(status = DownloadStatus.Success))
        Files.move(
            File(tempDir, "${embeddedTarget.id}.completion").toPath(),
            File(tempDir, "${filenameTarget.id}.completion").toPath(),
        )
        journal.recordCompletedTask(validTarget.copy(status = DownloadStatus.Success))

        recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))

        val rows = historyRepository.getAllTasks()
        assertEquals(
            DownloadStatus.Downloading,
            rows.single { it.id == embeddedTarget.id }.status,
            "文件名与内容 ID 冲突时不能把任何可能的目标误标为失败",
        )
        assertEquals(DownloadStatus.Downloading, rows.single { it.id == filenameTarget.id }.status)
        assertEquals(
            DownloadStatus.Success,
            rows.single { it.id == validTarget.id }.status,
            "身份冲突日志不得阻断其他有效日志回放",
        )
        assertTrue(File(tempDir, "${filenameTarget.id}.completion").exists())
        assertFalse(File(tempDir, "${validTarget.id}.completion").exists())
    }

    @Test
    fun `无法识别目标的日志不阻断其他日志并保守跳过中断对账`() = runBlocking {
        val completed = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val unrelated = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val journal = DownloadCompletionJournal(tempDir)
        journal.recordCompletedTask(completed.copy(status = DownloadStatus.Success))
        val unknownLog = File(tempDir, "0.unknown.completion").apply {
            writeBytes(byteArrayOf(0, 1, 2, 3))
        }

        val recoveryError = runCatching {
            recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))
        }.exceptionOrNull()

        val rows = historyRepository.getAllTasks()
        assertEquals(
            DownloadStatus.Success,
            rows.single { it.id == completed.id }.status,
            "无法关联的日志不得阻断其他可识别成功日志回放",
        )
        assertEquals(
            DownloadStatus.Downloading,
            rows.single { it.id == unrelated.id }.status,
            "无法识别日志目标时应保守跳过中断任务对账",
        )
        assertTrue(unknownLog.exists(), "无法识别目标的日志应保留供后续检查")
        assertEquals(null, recoveryError, "未知目标应被隔离处理，不应中止启动恢复")
    }

    @Test
    fun `单个中断任务对账更新失败不阻断后续任务`() = runBlocking {
        val protected = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val failing = historyRepository.saveTask(task(DownloadStatus.Downloading))
        val later = historyRepository.saveTask(task(DownloadStatus.Downloading))
        File(tempDir, "${protected.id}.completion").writeBytes(byteArrayOf(0, 1, 2, 3))
        driver.execute(
            null,
            "CREATE TRIGGER reject_interrupted_update BEFORE UPDATE OF status ON task " +
                "WHEN OLD.id = ${failing.id} AND NEW.status = 3 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated interrupted task update failure'); END",
            0,
        )

        val recoveryError = runCatching {
            recoverInterruptedDownloadTasks(driver, historyRepository, DownloadCompletionJournal(tempDir))
        }.exceptionOrNull()

        val rows = historyRepository.getAllTasks()
        assertEquals(
            DownloadStatus.Failed,
            rows.single { it.id == later.id }.status,
            "单条更新失败不得回滚或阻断后续无关任务",
        )
        assertEquals(DownloadStatus.Downloading, rows.single { it.id == protected.id }.status)
        assertEquals(DownloadStatus.Downloading, rows.single { it.id == failing.id }.status)
        assertEquals(null, recoveryError, "单条对账失败应记录并继续，而不是中止整个恢复")
    }

    private fun task(status: DownloadStatus) = DownloadTaskHistory(
        id = 0L,
        illustId = 624001L,
        pageIndex = 2,
        title = "journal recovery",
        userName = "artist",
        remoteUrl = "https://i.pximg.net/journal.jpg",
        fileName = "624001_p2.jpg",
        status = status,
        sanityLevel = 2,
        userId = 900L,
        medium = "https://i.pximg.net/medium.jpg",
    )
}
