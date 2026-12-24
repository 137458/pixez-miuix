package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.task.TaskDatabase
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 下载任务历史仓储测试：验证保存/查询往返、状态过滤、按时间倒序与查询上限。
 */
class DownloadHistoryRepositoryTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repository: DownloadHistoryRepository

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        TaskDatabase.Schema.create(driver)
        repository = DownloadHistoryRepository(driver)
    }

    @After
    fun tearDown() {
        driver.close()
    }

    private fun task(id: Long, url: String, status: DownloadStatus = DownloadStatus.Success, marker: Int = 0) = DownloadTaskHistory(
        id = id,
        illustId = 100L + marker,
        pageIndex = 0,
        title = "title-$marker",
        userName = "user-$marker",
        remoteUrl = url,
        fileName = "file-$marker.jpg",
        status = status,
        sanityLevel = 2,
        userId = 900L,
        medium = "m",
    )

    @Test
    fun `保存新任务分配自增 id 且往返字段完整`() = runBlocking {
        val saved = repository.saveTask(task(0, "https://pximg/1.jpg", marker = 7))

        assertTrue(saved.id > 0, "新任务应分配自增 id")
        val loaded = repository.getAllTasks().single()
        assertEquals("title-7", loaded.title)
        assertEquals(107L, loaded.illustId)
        assertEquals("https://pximg/1.jpg", loaded.remoteUrl)
        assertEquals("m", loaded.medium)
        assertEquals(DownloadStatus.Success, loaded.status)
    }

    @Test
    fun `按已有 id 保存覆盖原行`() = runBlocking {
        val first = repository.saveTask(task(0, "u1"))
        repository.saveTask(first.copy(status = DownloadStatus.Failed))

        val loaded = repository.getAllTasks()
        assertEquals(1, loaded.size)
        assertEquals(DownloadStatus.Failed, loaded.single().status)
    }

    @Test
    fun `自定义文件名没有页码时从原图 URL 恢复页码`() = runBlocking {
        val customName = repository.saveTask(
            task(0, "https://i.pximg.net/img-original/100_p3.jpg", DownloadStatus.Downloading)
                .copy(pageIndex = 3, fileName = "script-output.jpg"),
        )
        val filenamePage = repository.saveTask(
            task(0, "https://i.pximg.net/img-original/200_p4.jpg", DownloadStatus.Downloading)
                .copy(pageIndex = 5, fileName = "custom_p5.jpg"),
        )

        val loaded = repository.getAllTasks().associateBy { it.id }

        assertEquals(3, loaded.getValue(customName.id).pageIndex, "脚本自定义名应回退到原图 URL 页码")
        assertEquals(5, loaded.getValue(filenamePage.id).pageIndex, "文件名显式页码优先于 URL 页码")
    }

    @Test
    fun `getAllTasks 按时间倒序且 limit 上限生效`() = runBlocking {
        for (i in 1..5) {
            repository.saveTask(task(0, "u$i", marker = i))
        }

        val limited = repository.getAllTasks(limit = 3)

        assertEquals(3, limited.size, "limit 应截断返回行数")
        assertEquals(listOf("title-5", "title-4", "title-3"), limited.map { it.title }, "limit 应保留最新写入的记录")
    }

    @Test
    fun `getTasksByStatus 仅返回对应状态且受 limit 约束`() = runBlocking {
        repository.saveTask(task(0, "u1", DownloadStatus.Downloading, marker = 1))
        repository.saveTask(task(0, "u2", DownloadStatus.Success, marker = 2))
        repository.saveTask(task(0, "u3", DownloadStatus.Downloading, marker = 3))
        repository.saveTask(task(0, "u4", DownloadStatus.Failed, marker = 4))

        val running = repository.getTasksByStatus(DownloadStatus.Downloading)

        assertEquals(2, running.size)
        assertTrue(running.all { it.status == DownloadStatus.Downloading })

        val limitedRunning = repository.getTasksByStatus(DownloadStatus.Downloading, limit = 1)
        assertEquals(1, limitedRunning.size)
    }

    @Test
    fun `非正历史 limit 不得把 SQLite 负 limit 解释为无限查询`() = runBlocking {
        repository.saveTask(task(0, "u1", DownloadStatus.Downloading))

        assertTrue(repository.getAllTasks(limit = 0).isEmpty(), "limit 为 0 应返回空列表")
        assertTrue(repository.getAllTasks(limit = -1).isEmpty(), "负 limit 不得变成 SQLite 的无限查询")
        assertTrue(
            repository.getTasksByStatus(DownloadStatus.Downloading, limit = -1).isEmpty(),
            "状态筛选查询也不得将负 limit 变为无限查询",
        )
    }

    @Test
    fun `deleteTask 删除指定行且 clearAll 清空`() = runBlocking {
        val first = repository.saveTask(task(0, "u1"))
        repository.saveTask(task(0, "u2"))

        repository.deleteTask(first.id)
        assertEquals(1, repository.getAllTasks().size)

        repository.clearAll()
        assertTrue(repository.getAllTasks().isEmpty())
    }

    @Test
    fun `concurrent new task saves keep distinct ids and later terminal writes cover every row`() = runBlocking {
        val count = 24
        val saved = withTimeout(5_000L) {
            coroutineScope {
                (0 until count).map { i ->
                    async(Dispatchers.Default) {
                        repository.saveTask(task(0, "https://pximg/$i.jpg", DownloadStatus.Downloading, marker = i))
                    }
                }.awaitAll()
            }
        }
        assertEquals(count, saved.map { it.id }.toSet().size, "并发新建的每页都必须获得唯一行号: ${saved.map { it.id }}")
        val rows = repository.getAllTasks(limit = count.toLong())
        assertEquals(count, rows.size, "每页新建历史都必须独立保留，不能被相同行号覆盖")
        assertEquals(saved.map { it.id }.toSet(), rows.map { it.id }.toSet())
        assertEquals(saved.associate { it.id to it.title }, rows.associate { it.id to it.title }, "返回的每个新行号必须对应自己的任务字段")

        val finalized = withTimeout(5_000L) {
            coroutineScope {
                saved.map { row ->
                    async(Dispatchers.Default) { repository.saveTask(row.copy(status = DownloadStatus.Failed)) }
                }.awaitAll()
            }
        }
        assertEquals(count, finalized.map { it.id }.toSet().size)
        val finalRows = repository.getAllTasks(limit = count.toLong())
        assertEquals(count, finalRows.size)
        assertTrue(finalRows.all { it.status == DownloadStatus.Failed }, "按返回行号写入终态必须覆盖所有记录: ${finalRows.groupingBy { it.status }.eachCount()}")
        assertEquals(saved.map { it.id }.toSet(), finalRows.map { it.id }.toSet())
    }

    @Test
    fun `删除下载中任务后迟到的成功终态不得重建历史`() = runBlocking {
        val first = repository.saveTask(task(0, "https://pximg/deleted.jpg", DownloadStatus.Downloading, marker = 41))
        repository.deleteTask(first.id)

        val finalized = repository.saveTask(first.copy(status = DownloadStatus.Success))

        assertEquals(first.id, finalized.id)
        assertTrue(
            repository.getAllTasks().isEmpty(),
            "删除后的任务即使稍后保存成功也不得重新出现在历史中: ${repository.getAllTasks().map { it.id to it.status }}",
        )
    }

    @Test
    fun `清空历史后在途任务的成功或失败回写均不得复活且新任务仍可创建`() = runBlocking {
        val completing = repository.saveTask(task(0, "https://pximg/cleared-success.jpg", DownloadStatus.Downloading, marker = 51))
        val failing = repository.saveTask(task(0, "https://pximg/cleared-failed.jpg", DownloadStatus.Downloading, marker = 52))
        repository.clearAll()

        repository.saveTask(completing.copy(status = DownloadStatus.Success))
        repository.saveTask(failing.copy(status = DownloadStatus.Failed))
        assertTrue(
            repository.getAllTasks().isEmpty(),
            "清空后在途任务的终态只能更新现存行，不能复活旧记录: ${repository.getAllTasks().map { it.id to it.status }}",
        )

        val fresh = repository.saveTask(task(0, "https://pximg/fresh.jpg", DownloadStatus.Downloading, marker = 53))
        assertTrue(fresh.id > 0)
        repository.saveTask(fresh.copy(status = DownloadStatus.Success))
        val remaining = repository.getAllTasks()
        assertEquals(listOf(fresh.id), remaining.map { it.id }, "清空后的新任务应正常分配独立行号并更新终态")
        assertEquals(DownloadStatus.Success, remaining.single().status)
        assertEquals("title-53", remaining.single().title)
    }

    @Test
    fun `删除一条任务后另一条任务的失败回写只更新现存行`() = runBlocking {
        val deleted = repository.saveTask(task(0, "https://pximg/deleted-sibling.jpg", DownloadStatus.Downloading, marker = 61))
        val survivor = repository.saveTask(task(0, "https://pximg/survivor.jpg", DownloadStatus.Downloading, marker = 62))
        repository.deleteTask(deleted.id)

        repository.saveTask(survivor.copy(status = DownloadStatus.Failed, title = "updated-survivor"))

        val rows = repository.getAllTasks()
        assertEquals(listOf(survivor.id), rows.map { it.id }, "只有仍存在的相邻任务可被更新，已删除行不得复活或挤掉其它记录")
        assertEquals(DownloadStatus.Failed, rows.single().status)
        assertEquals("updated-survivor", rows.single().title)
        assertEquals("file-62.jpg", rows.single().fileName)
    }

    @Test
    fun `markRetryStarted 精确区分成功开始、记录已删除与状态已变更`() = runBlocking {
        val failed = repository.saveTask(task(0, "https://pximg/retry-cas.jpg", DownloadStatus.Failed, marker = 71))

        assertEquals(RetryStartResult.Started, repository.markRetryStarted(failed))
        assertEquals(
            RetryStartResult.StatusChanged,
            repository.markRetryStarted(failed),
            "状态已转为 Downloading 后再次重试应报告 StatusChanged 而非误报已删除",
        )

        repository.deleteTask(failed.id)
        assertEquals(
            RetryStartResult.NotFound,
            repository.markRetryStarted(failed),
            "记录确实被删除后应报告 NotFound",
        )
    }
}
