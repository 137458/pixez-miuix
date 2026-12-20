package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.task.TaskDatabase
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.MetaPage
import com.perol.pixez.shared.data.model.MetaPageImageUrls
import com.perol.pixez.shared.data.model.MetaSinglePage
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.AppErrorKind
import com.perol.pixez.shared.platform.DownloadNotificationSink
import com.perol.pixez.shared.platform.DownloadNotifier
import com.perol.pixez.shared.platform.getAppCacheDirectory
import com.perol.pixez.shared.recoverInterruptedDownloadTasks
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TempDirIllustSaver
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

class DownloadRepositoryTest {

    private lateinit var tempDir: File
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var historyRepo: DownloadHistoryRepository
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var downloadRepo: DownloadRepository

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("pixez_test_dl").toFile()
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        TaskDatabase.Schema.create(driver)
        historyRepo = DownloadHistoryRepository(driver)

        settingsRepo = SettingsRepository(InMemorySettings())
        settingsRepo.storePath = tempDir.absolutePath

        downloadRepo = DownloadRepository(
            httpClient = HttpClient(),
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
    }

    @After
    fun tearDown() {
        driver.close()
        tempDir.deleteRecursively()
    }

    private fun createDummyIllust(
        id: Long = 123456L,
        title: String = "Test Artwork",
        userId: Long = 7890,
        userName: String = "ArtistA",
    ): Illust {
        return Illust(
            id = id,
            title = title,
            type = "illust",
            imageUrls = ImageUrls(
                squareMedium = "https://i.pximg.net/sq.jpg",
                medium = "https://i.pximg.net/med.jpg",
                large = "https://i.pximg.net/large.jpg",
            ),
            caption = "caption",
            restrict = 0,
            user = IllustUser(
                id = userId,
                name = userName,
                account = "artist_a",
                profileImageUrls = IllustProfileImageUrls(""),
                isFollowed = false,
            ),
            tags = emptyList(),
            tools = emptyList(),
            createDate = "2026-01-01",
            pageCount = 1,
            width = 1000,
            height = 1000,
            sanityLevel = 2,
            xRestrict = 0,
            series = null,
            metaSinglePage = null,
            metaPages = emptyList(),
            totalView = 100,
            totalBookmarks = 50,
            isBookmarked = false,
            visible = true,
            isMuted = false,
            illustAIType = 1,
            illustBookStyle = 0,
        )
    }

    @Test
    fun `buildFileName with default format produces correct name`() {
        val illust = createDummyIllust(id = 999888L, title = "Hello World")
        val fileName = downloadRepo.buildFileName(
            illust = illust,
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/img-original/img/2026/01/01/00/00/00/999888_p0.jpg",
        )
        assertEquals("999888_p0.jpg", fileName)
    }

    @Test
    fun `buildFileName with custom template replaces all placeholders`() {
        settingsRepo.format = "{user_name}_{user_id}_{title}_{illust_id}_p{part}"
        val illust = createDummyIllust(
            id = 555666L,
            title = "My Masterpiece",
            userId = 1234L,
            userName = "Painter",
        )
        val fileName = downloadRepo.buildFileName(
            illust = illust,
            pageIndex = 2,
            remoteUrl = "https://i.pximg.net/img-original/555666_p2.png",
        )
        assertEquals("Painter_1234_My Masterpiece_555666_p2.png", fileName)
    }

    @Test
    fun `buildFileName sanitizes illegal characters in title and author name`() {
        settingsRepo.format = "{user_name}_{title}"
        val illust = createDummyIllust(
            title = "A/B\\C:D*E?F\"G<H>I|End",
            userName = "Artist/Slash",
        )
        val fileName = downloadRepo.buildFileName(
            illust = illust,
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/sample.jpg",
        )
        assertEquals("Artist_Slash_A_B_C_D_E_F_G_H_I_End.jpg", fileName)
    }

    @Test
    fun `saveUgoiraZip saves to disk and creates history record`() = runBlocking {
        val illust = createDummyIllust(id = 888999L, title = "Animated Ugoira")
        val dummyZipBytes = "PK_DUMMY_ZIP_DATA".encodeToByteArray()

        val savedPath = downloadRepo.saveUgoiraZip(
            illust = illust,
            bytes = dummyZipBytes,
            zipUrl = "https://i.pximg.net/ugoira600x600.zip",
        )

        assertTrue(File(savedPath).exists(), "Saved ZIP file must exist on disk")
        assertEquals("PK_DUMMY_ZIP_DATA", File(savedPath).readText())

        val historyTasks = historyRepo.getAllTasks()
        val recordedTask = historyTasks.firstOrNull { it.illustId == 888999L }
        assertTrue(recordedTask != null, "History must contain the ugoira task")
        assertEquals(DownloadStatus.Success, recordedTask.status)
        assertEquals("888999_ugoira.zip", recordedTask.fileName)
    }

    @Test
    fun `saveUgoiraZip with singleFolder false creates artist subfolder`() = runBlocking {
        settingsRepo.singleFolder = false
        val illust = createDummyIllust(id = 777111L, title = "Subdir Ugoira", userId = 4321L, userName = "SubdirArtist")
        val dummyZipBytes = "PK_SUBDIR_ZIP_DATA".encodeToByteArray()

        val savedPath = downloadRepo.saveUgoiraZip(
            illust = illust,
            bytes = dummyZipBytes,
            zipUrl = "https://i.pximg.net/sub_ugoira600x600.zip",
        )

        val file = File(savedPath)
        assertTrue(file.exists())
        assertEquals("SubdirArtist_4321", requireNotNull(file.parentFile).name)
    }

    @Test
    fun `saveUgoiraZipFromFile 从临时文件保存 zip 并写入历史记录`() = runBlocking {
        val illust = createDummyIllust(id = 888997L, title = "Animated Ugoira From File")
        val sourceFile = File(tempDir, "ugoira_src_${System.currentTimeMillis()}.zip").apply {
            writeText("PK_FILE_ZIP_DATA")
        }

        val savedPath = downloadRepo.saveUgoiraZipFromFile(
            illust = illust,
            zipPath = sourceFile.absolutePath.toPath(),
            zipUrl = "https://i.pximg.net/file_ugoira600x600.zip",
        )

        assertTrue(File(savedPath).exists(), "Saved ZIP file must exist on disk")
        assertEquals("PK_FILE_ZIP_DATA", File(savedPath).readText(), "保存内容应与来源临时文件一致")

        val historyTasks = historyRepo.getAllTasks()
        val recordedTask = historyTasks.firstOrNull { it.illustId == 888997L }
        assertTrue(recordedTask != null, "History must contain the ugoira task")
        assertEquals(DownloadStatus.Success, recordedTask.status)
        assertEquals("888997_ugoira.zip", recordedTask.fileName)
    }

    // ---------- 高-6b：task.error 写稳定错误码，不再存异常消息 ----------

    /** 图片 host 白名单与 HTTPS 校验共同不可达的 URL：稳定触发下载失败路径，不依赖外网。 */
    private val unreachableUrl = "https://127.0.0.1:1/denied.jpg"

    @Test
    fun `download 失败时任务状态为 Failed 且 error 是稳定错误码`() = runBlocking {
        val illust = createDummyIllust(id = 666001L).copy(
            metaSinglePage = MetaSinglePage(originalImageUrl = unreachableUrl),
        )

        val task = downloadRepo.download(illust, pageIndex = 0)

        assertEquals(DownloadStatus.Failed, task.status)
        assertEquals(AppErrorKind.DOWNLOAD_FAILED.code, task.error)
    }

    @Test
    fun `download 失败的 error 不包含原始异常消息`() = runBlocking {
        val illust = createDummyIllust(id = 666002L).copy(
            metaSinglePage = MetaSinglePage(originalImageUrl = unreachableUrl),
        )

        val task = downloadRepo.download(illust, pageIndex = 0)

        assertEquals(DownloadStatus.Failed, task.status)
        assertFalse(task.error.isNullOrBlank())
        assertFalse(task.error.contains("不受信任"), "error 不得透出内部异常消息: ${task.error}")
        assertFalse(task.error.contains("Exception"), "error 不得透出异常类型名: ${task.error}")
    }

    @Test
    fun `retry 失败时错误码稳定且历史回写为 Failed`() = runBlocking {
        val pending = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666003L,
                pageIndex = 0,
                title = "Retry Target",
                userName = "ArtistA",
                remoteUrl = unreachableUrl,
                fileName = "666003_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        assertTrue(pending.id > 0, "历史记录必须已持久化")

        suspendRunCatchingNonCancel { downloadRepo.retry(pending) }

        val recorded = historyRepo.getAllTasks().firstOrNull { it.id == pending.id }
        assertTrue(recorded != null, "历史记录必须仍存在")
        assertEquals(DownloadStatus.Failed, recorded.status)
    }

    @Test
    fun `历史行已删除时重试在网络和保存前失败`() = runBlocking {
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requests.incrementAndGet()
                    respond(
                        content = ByteReadChannel(byteArrayOf(4, 5, 6)),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, "3"),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val history = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666005L,
                pageIndex = 0,
                title = "Deleted retry target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/deleted_retry_target.jpg",
                fileName = "666005_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        historyRepo.deleteTask(history.id)

        try {
            val result = runCatching { repo.retry(history) }

            assertTrue(result.isFailure, "当前已不存在的历史记录不得启动重试")
            assertEquals(0, requests.get(), "无对应历史时不得发起原图请求")
            assertFalse(File(tempDir, "666005_p0.jpg").exists(), "无对应历史时不得保存文件")
            assertTrue(historyRepo.getAllTasks().isEmpty(), "重试不得重新创建已删除的历史")
        } finally {
            client.close()
        }
    }

    @Test
    fun `过期失败快照不覆盖已成功状态且最新成功记录仍可重试`() = runBlocking {
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val payload = byteArrayOf(10, 11, 12)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requests.incrementAndGet()
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val failedSnapshot = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666007L,
                pageIndex = 0,
                title = "Stale retry target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/stale_retry_target.jpg",
                fileName = "666007_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        val succeeded = failedSnapshot.copy(status = DownloadStatus.Success)
        historyRepo.saveTask(succeeded)

        try {
            val staleAttempt = runCatching { repo.retry(failedSnapshot) }

            assertTrue(staleAttempt.isFailure, "过期失败快照不得覆盖或重试当前成功记录")
            assertEquals(0, requests.get(), "状态不匹配时不得发起网络请求")
            assertEquals(DownloadStatus.Success, historyRepo.getAllTasks().single().status)

            val explicitRetry = repo.retry(succeeded)
            assertEquals(DownloadStatus.Success, explicitRetry.status, "显式重试当前成功记录仍符合仓库契约")
            assertEquals(1, requests.get())
        } finally {
            client.close()
        }
    }

    @Test
    fun `重试无法持久化 Downloading 时在网络前失败并释放重试占用`() = runBlocking {
        driver.execute(
            null,
            "CREATE TRIGGER reject_retry_start BEFORE UPDATE OF status ON task WHEN NEW.status = 1 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated retry start write failure'); END",
            0,
        )
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val payload = byteArrayOf(7, 8, 9)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requests.incrementAndGet()
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val history = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666006L,
                pageIndex = 0,
                title = "Retry start target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/retry_start_target.jpg",
                fileName = "666006_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )

        try {
            val blocked = runCatching { repo.retry(history) }

            assertTrue(blocked.isFailure, "Downloading 状态写入失败必须终止重试")
            assertEquals(0, requests.get(), "状态写入失败时不得发起原图请求")
            assertFalse(File(tempDir, history.fileName).exists(), "状态写入失败时不得保存文件")
            assertEquals(DownloadStatus.Failed, historyRepo.getAllTasks().single().status)

            driver.execute(null, "DROP TRIGGER reject_retry_start", 0)
            val retried = repo.retry(history)
            assertEquals(DownloadStatus.Success, retried.status, "启动写入失败后应释放同一历史的重试占用")
            assertEquals(1, requests.get())
        } finally {
            client.close()
        }
    }

    @Test
    fun `不同仓库实例并发重试同一历史时第二个调用不得覆盖活动状态`() = runBlocking {
        val requestStarted = CompletableDeferred<Unit>()
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requests.incrementAndGet()
                    requestStarted.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val firstRepo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val secondRepo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val history = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666008L,
                pageIndex = 0,
                title = "Concurrent retry target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/concurrent_retry_target.jpg",
                fileName = "666008_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )

        val first = launch {
            assertFailsWith<CancellationException> { firstRepo.retry(history) }
        }
        try {
            requestStarted.await()

            val secondAttempt = withTimeoutOrNull(1_000) {
                runCatching { secondRepo.retry(history) }
            }

            assertTrue(secondAttempt?.isFailure == true, "另一个仓库实例不得并发启动同一历史重试")
            assertEquals(1, requests.get(), "同一历史只有第一个调用可以发起原图请求")
            assertEquals(DownloadStatus.Downloading, historyRepo.getAllTasks().single().status)
            first.cancelAndJoin()
            assertEquals(DownloadStatus.Failed, historyRepo.getAllTasks().single().status)
        } finally {
            first.cancelAndJoin()
            client.close()
        }
    }

    // ---------- R-12a：保存阶段失败时下载临时文件必须一并清理 ----------

    @Test
    fun `保存失败时临时文件被删除`() = runBlocking {
        val repo = newCappedDownloadRepo(maxBytes = 1_000L)
        stubBody = ByteArray(64) { 7 }
        stubDeclaredLength = 64L

        // 路径穿越文件名会让 FileNamePolicy.requireSafeBaseName 抛错，从而在下载成功之后、保存之前失败。
        val pending = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 666004L,
                pageIndex = 0,
                title = "Unsafe File Name",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/unsafe.jpg",
                fileName = "../evil.png",
                status = DownloadStatus.Failed,
            ),
        )
        assertTrue(pending.id > 0, "历史记录必须已持久化")
        val before = tempFileLeftovers()

        val failure = runCatching { repo.retry(pending) }

        assertTrue(failure.isFailure, "含目录分隔符的文件名必须让保存失败")
        val leftovers = tempFileLeftovers() - before.toSet()
        // 实现修复前这里会真的泄漏临时文件，断言前先删掉本用例的产物，避免污染同类其它用例。
        deleteTempLeftovers(leftovers)
        assertTrue(leftovers.isEmpty(), "保存失败后不得残留下载临时文件，实际残留: $leftovers")
    }

    // ---------- 风险1：下载流式大小上限与临时文件清理 ----------

    /** 由用例改写的桩响应：字节体与显式 Content-Length（null = 不声明长度）。 */
    private var stubBody: ByteArray = ByteArray(0)
    private var stubDeclaredLength: Long? = null

    private fun newCappedDownloadRepo(
        maxBytes: Long,
        notifier: DownloadNotificationSink = DownloadNotifier(),
    ): DownloadRepository {
        val mockClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    val headerPairs = buildList {
                        add(HttpHeaders.ContentType to listOf("application/octet-stream"))
                        stubDeclaredLength?.let { add(HttpHeaders.ContentLength to listOf(it.toString())) }
                    }
                    respond(
                        content = ByteReadChannel(stubBody),
                        status = HttpStatusCode.OK,
                        headers = headersOf(*headerPairs.toTypedArray()),
                    )
                }
            }
        }
        return DownloadRepository(
            httpClient = mockClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            notifier = notifier,
            settingsRepository = settingsRepo,
            maxDownloadBytes = maxBytes,
        )
    }

    /** 缓存目录中当前残留的下载临时文件名（目录不存在时为空）。 */
    private fun tempFileLeftovers(): List<String> {
        val cacheDir = getAppCacheDirectory()
        if (!FileSystem.SYSTEM.exists(cacheDir)) return emptyList()
        return FileSystem.SYSTEM.list(cacheDir)
            .map { it.name }
            .filter { it.startsWith("dl_temp_") || it.startsWith("dl_retry_") }
    }

    /** 删除指定的下载临时文件（尽力而为，失败不影响断言结果）。 */
    private fun deleteTempLeftovers(names: List<String>) {
        val cacheDir = getAppCacheDirectory()
        names.forEach { name ->
            runCatching { FileSystem.SYSTEM.delete(cacheDir.resolve(name), mustExist = false) }
        }
    }

    private fun illustWithUrl(url: String): Illust = createDummyIllust().copy(
        metaSinglePage = MetaSinglePage(originalImageUrl = url),
    )

    @Test
    fun `流式下载超过大小上限时任务失败且清理临时文件`() = runBlocking {
        val repo = newCappedDownloadRepo(maxBytes = 1_000L)
        stubBody = ByteArray(5_000) // 无声明长度，仅靠流中累计字节上限拦截

        val task = repo.download(illustWithUrl("https://i.pximg.net/huge.bin"), pageIndex = 0)

        assertEquals(DownloadStatus.Failed, task.status, "超过流式上限的下载必须失败")
        assertEquals(AppErrorKind.DOWNLOAD_FAILED.code, task.error)
        val leftovers = tempFileLeftovers()
        assertTrue(leftovers.isEmpty(), "失败后不得残留下载临时文件，实际残留: $leftovers")
    }

    @Test
    fun `Content-Length 声明超过上限时直接拒绝下载`() = runBlocking {
        val repo = newCappedDownloadRepo(maxBytes = 1_000L)
        stubBody = ByteArray(64)
        stubDeclaredLength = 5_000_000_000L

        val task = repo.download(illustWithUrl("https://i.pximg.net/oversize.jpg"), pageIndex = 0)

        assertEquals(DownloadStatus.Failed, task.status, "声明长度超限必须在落盘前拒绝")
        val leftovers = tempFileLeftovers()
        assertTrue(leftovers.isEmpty(), "拒绝后不得残留临时文件，实际残留: $leftovers")
    }

    @Test
    fun `实际字节数与 Content-Length 不符时拒绝截断响应`() = runBlocking {
        val repo = newCappedDownloadRepo(maxBytes = 1_000L)
        stubBody = ByteArray(50)
        stubDeclaredLength = 100L

        val task = repo.download(illustWithUrl("https://i.pximg.net/truncated.jpg"), pageIndex = 0)

        assertEquals(DownloadStatus.Failed, task.status, "声明 100 字节实收 50 字节的截断响应必须失败")
        val leftovers = tempFileLeftovers()
        assertTrue(leftovers.isEmpty(), "失败后不得残留下载临时文件，实际残留: $leftovers")
    }

    @Test
    fun `限额内的正常下载成功保存且消费临时文件`() = runBlocking {
        val repo = newCappedDownloadRepo(maxBytes = 1_000L)
        stubBody = ByteArray(100) { (it % 251).toByte() }
        stubDeclaredLength = 100L

        val task = repo.download(illustWithUrl("https://i.pximg.net/ok.jpg"), pageIndex = 0)

        assertEquals(DownloadStatus.Success, task.status, "限额内的正常下载必须成功")
        val saved = tempDir.walkTopDown().filter { it.isFile && it.name == "123456_p0.jpg" }.firstOrNull()
            ?: fail("保存文件必须存在")
        assertContentEquals(stubBody, saved.readBytes(), "保存内容应与响应一致")
        val leftovers = tempFileLeftovers()
        assertTrue(leftovers.isEmpty(), "保存成功后临时文件应被消费，实际残留: $leftovers")
    }

    @Test
    fun `下载取消时将持久化任务状态更新为 Failed 而不长期停留在 Downloading`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val blockingClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = blockingClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val illust = illustWithUrl("https://i.pximg.net/cancel_target.jpg").copy(id = 777001L)
        blockingClient.use {
            withTimeout(5_000) {
                val job = launch {
                    assertFailsWith<CancellationException> { repo.download(illust, pageIndex = 0) }
                }
                started.await()
                job.cancelAndJoin()
                assertTrue(job.isCancelled, "首次下载取消必须继续向上传播")
            }
        }
        val recorded = historyRepo.getAllTasks().firstOrNull { it.illustId == 777001L }
        assertTrue(recorded != null, "取消前应已创建历史记录")
        assertEquals(DownloadStatus.Failed, recorded.status, "取消后任务状态不得永久停留在 Downloading")
        assertTrue(tempFileLeftovers().isEmpty(), "首次下载取消后不得残留临时文件")
    }

    @Test
    fun `重试下载在 HTTP 阻塞期间取消时保留原历史记录并传播取消`() = runBlocking {
        val requestStarted = CompletableDeferred<Unit>()
        val blockingClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    requestStarted.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = blockingClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 777004L,
                pageIndex = 2,
                title = "Retry Cancellation Target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/retry_cancel.jpg",
                fileName = "777004_p2.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        val leftoversBefore = tempFileLeftovers().toSet()
        blockingClient.use {
            withTimeout(5_000) {
                val firstRead = CompletableDeferred<Unit>()
                val statuses = async(start = CoroutineStart.UNDISPATCHED) {
                    repo.taskEventFlow.take(2).map {
                        val task = historyRepo.getAllTasks().single()
                        assertEquals(original.id, task.id)
                        firstRead.complete(Unit)
                        task.status
                    }.toList()
                }
                val retry = launch {
                    assertFailsWith<CancellationException> { repo.retry(original) }
                }
                requestStarted.await()
                firstRead.await()
                retry.cancelAndJoin()
                assertTrue(retry.isCancelled, "取消重试后协程必须结束")
                assertEquals(listOf(DownloadStatus.Downloading, DownloadStatus.Failed), statuses.await())
            }
        }

        val history = historyRepo.getAllTasks()
        assertEquals(1, history.size, "取消重试不得插入第二条历史记录")
        val recorded = history.single()
        assertEquals(original.id, recorded.id, "取消重试必须保留原历史记录 ID")
        assertEquals(DownloadStatus.Failed, recorded.status, "取消重试的终态必须为 Failed")
        assertEquals(original.illustId, recorded.illustId)
        assertEquals(original.pageIndex, recorded.pageIndex)
        assertTrue(
            (tempFileLeftovers().toSet() - leftoversBefore).isEmpty(),
            "HTTP 阻塞期间取消不得残留重试临时文件",
        )
    }

    @Test
    fun `并发调用 downloadAllPages 共享全局并发上限`() = runBlocking {
        settingsRepo.maxRunningTask = 1
        val activeRequests = java.util.concurrent.atomic.AtomicInteger(0)
        val maxObservedActive = java.util.concurrent.atomic.AtomicInteger(0)
        val firstStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()
        val requestSeq = java.util.concurrent.atomic.AtomicInteger(0)

        val concurrencyClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    val seq = requestSeq.incrementAndGet()
                    val cur = activeRequests.incrementAndGet()
                    maxObservedActive.accumulateAndGet(cur) { a, b -> maxOf(a, b) }
                    if (cur > 1) {
                        releaseFirst.complete(Unit)
                    }
                    if (seq == 1) {
                        firstStarted.complete(Unit)
                        kotlinx.coroutines.withTimeoutOrNull(300) { releaseFirst.await() }
                    } else {
                        kotlinx.coroutines.delay(50)
                    }
                    activeRequests.decrementAndGet()
                    respond(
                        content = ByteReadChannel(byteArrayOf(1, 2, 3, 4)),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, "4"),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = concurrencyClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val illust1 = illustWithUrl("https://i.pximg.net/concurrent1.jpg").copy(id = 777002L)
        val illust2 = illustWithUrl("https://i.pximg.net/concurrent2.jpg").copy(id = 777003L)

        val job1 = launch { repo.downloadAllPages(illust1) }
        firstStarted.await()
        val job2 = launch { repo.downloadAllPages(illust2) }
        kotlinx.coroutines.delay(80)
        releaseFirst.complete(Unit)
        job1.join()
        job2.join()

        assertEquals(1, maxObservedActive.get(), "多次并发 downloadAllPages 共享全局上限=1，不应同时超过 1 个活跃下载")
    }

    @Test
    fun `downloadAllPages 多页作品保存全部页面并依次上报进度`() = runBlocking {
        val multiPageClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val pageTag = request.url.encodedPath.substringAfterLast('/').encodeToByteArray()
                    respond(
                        content = ByteReadChannel(pageTag),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, pageTag.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = multiPageClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val pages = (0 until 3).map { p ->
            val url = "https://i.pximg.net/img-original/img/888001_p$p.png"
            MetaPage(
                imageUrls = MetaPageImageUrls(
                    squareMedium = url,
                    medium = url,
                    large = url,
                    original = url,
                ),
            )
        }
        val illust = createDummyIllust(id = 888001L).copy(
            pageCount = 3,
            metaPages = pages,
        )

        val progressEvents = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
        val tasks = repo.downloadAllPages(illust, onProgress = { completed, total ->
            progressEvents += completed to total
        })

        assertEquals(3, tasks.size)
        assertTrue(tasks.all { it.status == DownloadStatus.Success }, "多页下载应全部成功")
        assertEquals(setOf(1 to 3, 2 to 3, 3 to 3), progressEvents.toSet())
        (0 until 3).forEach { p ->
            val task = tasks[p]
            assertEquals(p, task.pageIndex)
            val savedFile = tempDir.walkTopDown().firstOrNull { it.isFile && it.name == task.fileName }
                ?: fail("第 $p 页目标文件未落盘: ${task.fileName}")
            assertEquals("888001_p$p.png", savedFile.readText(), "第 $p 页文件内容应与源响应一致")
        }
    }

    @Test
    fun `downloadAllPages 部分页面失败时其余页面仍正常保存且失败页记录状态`() = runBlocking {
        val partialFailClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    if (request.url.encodedPath.endsWith("_p1.png")) {
                        respond(
                            content = ByteReadChannel("not found"),
                            status = HttpStatusCode.NotFound,
                        )
                    } else {
                        val bytes = byteArrayOf(7, 8, 9)
                        respond(
                            content = ByteReadChannel(bytes),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                        )
                    }
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = partialFailClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val pages = (0 until 3).map { p ->
            val url = "https://i.pximg.net/img-original/img/888002_p$p.png"
            MetaPage(
                imageUrls = MetaPageImageUrls(
                    squareMedium = url,
                    medium = url,
                    large = url,
                    original = url,
                ),
            )
        }
        val illust = createDummyIllust(id = 888002L).copy(
            pageCount = 3,
            metaPages = pages,
        )

        val tasks = repo.downloadAllPages(illust)

        assertEquals(3, tasks.size)
        assertEquals(DownloadStatus.Success, tasks[0].status)
        assertEquals(DownloadStatus.Failed, tasks[1].status)
        assertEquals(DownloadStatus.Success, tasks[2].status)
    }

    @Test
    fun `提高最大并发任务数后等待中的下载立即开始`() = runBlocking {
        settingsRepo.maxRunningTask = 1
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val raisingClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    if (request.url.encodedPath.endsWith("raise_concurrency_first.jpg")) {
                        firstStarted.complete(Unit)
                        releaseFirst.await()
                    } else {
                        secondStarted.complete(Unit)
                    }
                    val bytes = byteArrayOf(5, 6, 7)
                    respond(
                        content = ByteReadChannel(bytes),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = raisingClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val firstIllust = illustWithUrl("https://i.pximg.net/raise_concurrency_first.jpg").copy(id = 777010L)
        val secondIllust = illustWithUrl("https://i.pximg.net/raise_concurrency_second.jpg").copy(id = 777011L)
        raisingClient.use {
            val first = launch { repo.download(firstIllust, pageIndex = 0) }
            try {
                withTimeout(5_000) { firstStarted.await() }
                val second = launch { repo.download(secondIllust, pageIndex = 0) }
                try {
                    delay(100)
                    val beforeRaise = withTimeoutOrNull(200) { secondStarted.await() }
                    assertEquals(null, beforeRaise, "上限为 1 且首个任务未结束时，第二个下载必须等待")

                    settingsRepo.maxRunningTask = 2
                    val startedAfterRaise = withTimeoutOrNull(2_000) { secondStarted.await() }
                    assertTrue(startedAfterRaise != null, "调高并发上限后，等待中的下载必须在新上限生效时立即开始")
                } finally {
                    releaseFirst.complete(Unit)
                    second.join()
                }
            } finally {
                releaseFirst.complete(Unit)
                first.join()
            }
        }
        assertEquals(DownloadStatus.Success, historyRepo.getAllTasks().first { it.illustId == 777010L }.status)
        assertEquals(DownloadStatus.Success, historyRepo.getAllTasks().first { it.illustId == 777011L }.status)
    }
    @Test
    fun `同一历史记录并发重试只执行一次下载`() = runBlocking {
        val requestCount = java.util.concurrent.atomic.AtomicInteger(0)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    requestCount.incrementAndGet()
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    val bytes = byteArrayOf(1, 2, 3)
                    respond(
                        content = ByteReadChannel(bytes),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 777020L,
                pageIndex = 0,
                title = "Duplicate Retry Target",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/duplicate_retry.jpg",
                fileName = "777020_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        client.use {
            val first = async { repo.retry(original) }
            try {
                withTimeout(5_000) { firstStarted.await() }
                val duplicate = async { runCatching { repo.retry(original) } }
                try {
                    val duplicateResult = withTimeoutOrNull(1_000) { duplicate.await() }
                    assertTrue(
                        duplicateResult != null,
                        "同一记录重试进行中，重复调用应立即被拒绝；实际请求数=${requestCount.get()}",
                    )
                    assertTrue(
                        duplicateResult.exceptionOrNull() is IllegalStateException,
                        "重复重试应返回明确的 IllegalStateException，实际=$duplicateResult",
                    )
                    assertEquals(1, requestCount.get(), "重复重试不得发起第二个网络请求")
                    releaseFirst.complete(Unit)
                    assertEquals(DownloadStatus.Success, first.await().status)
                } finally {
                    releaseFirst.complete(Unit)
                    duplicate.join()
                }
            } finally {
                releaseFirst.complete(Unit)
                first.join()
            }
        }
        val history = historyRepo.getAllTasks()
        assertEquals(1, history.size, "并发重试不得新增或删除历史记录")
        assertEquals(original.id, history.single().id)
        assertEquals(DownloadStatus.Success, history.single().status)
    }

    @Test
    fun `并发重试不同历史记录互不阻塞`() = runBlocking {
        settingsRepo.maxRunningTask = 2
        val firstStarted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val releaseBoth = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val isFirst = request.url.encodedPath.endsWith("parallel_retry_first.jpg")
                    if (isFirst) firstStarted.complete(Unit) else secondStarted.complete(Unit)
                    releaseBoth.await()
                    val bytes = if (isFirst) byteArrayOf(11, 12) else byteArrayOf(21, 22, 23)
                    respond(
                        content = ByteReadChannel(bytes),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        fun failedRecord(illustId: Long, name: String) = DownloadTaskHistory(
            id = 0,
            illustId = illustId,
            pageIndex = 0,
            title = name,
            userName = "ArtistA",
            remoteUrl = "https://i.pximg.net/$name.jpg",
            fileName = "$illustId" + "_p0.jpg",
            status = DownloadStatus.Failed,
        )
        val firstOriginal = historyRepo.saveTask(failedRecord(777021L, "parallel_retry_first"))
        val secondOriginal = historyRepo.saveTask(failedRecord(777022L, "parallel_retry_second"))
        client.use {
            val first = async { repo.retry(firstOriginal) }
            val second = async { repo.retry(secondOriginal) }
            try {
                withTimeout(5_000) {
                    firstStarted.await()
                    secondStarted.await()
                }
                releaseBoth.complete(Unit)
                assertEquals(DownloadStatus.Success, first.await().status)
                assertEquals(DownloadStatus.Success, second.await().status)
            } finally {
                releaseBoth.complete(Unit)
                first.join()
                second.join()
            }
        }
        val rows = historyRepo.getAllTasks().associateBy { it.id }
        assertEquals(setOf(firstOriginal.id, secondOriginal.id), rows.keys)
        assertTrue(rows.values.all { it.status == DownloadStatus.Success }, "不同记录的重试应各自成功")
        assertEquals("777021_p0.jpg", rows.getValue(firstOriginal.id).fileName)
        assertEquals("777022_p0.jpg", rows.getValue(secondOriginal.id).fileName)
    }

    @Test
    fun `取消重试后同一历史记录可再次重试`() = runBlocking {
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val firstStarted = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    if (attempts.incrementAndGet() == 1) {
                        firstStarted.complete(Unit)
                        awaitCancellation()
                    }
                    val bytes = byteArrayOf(4, 5, 6)
                    respond(
                        content = ByteReadChannel(bytes),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 777023L,
                pageIndex = 0,
                title = "Retry After Cancellation",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/retry_after_cancel.jpg",
                fileName = "777023_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        client.use {
            withTimeout(5_000) {
                val job = launch { assertFailsWith<CancellationException> { repo.retry(original) } }
                firstStarted.await()
                job.cancelAndJoin()
                assertTrue(job.isCancelled, "取消失败后必须清理该记录的重试占用")
            }
            assertEquals(DownloadStatus.Failed, historyRepo.getAllTasks().single().status)
            val retried = withTimeout(5_000) { repo.retry(original) }
            assertEquals(DownloadStatus.Success, retried.status)
        }
        assertEquals(2, attempts.get(), "取消后再次重试必须真正发起请求，而不是被旧占用拒绝")
        val rows = historyRepo.getAllTasks()
        assertEquals(1, rows.size)
        assertEquals(original.id, rows.single().id)
        assertEquals(DownloadStatus.Success, rows.single().status)
    }

    @Test
    fun `重试失败后同一历史记录可再次重试`() = runBlocking {
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    if (attempts.incrementAndGet() == 1) {
                        respond("missing", HttpStatusCode.NotFound)
                    } else {
                        val bytes = byteArrayOf(7, 8)
                        respond(
                            content = ByteReadChannel(bytes),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                        )
                    }
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 777024L,
                pageIndex = 0,
                title = "Retry After Failure",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/retry_after_failure.jpg",
                fileName = "777024_p0.jpg",
                status = DownloadStatus.Failed,
            ),
        )
        client.use {
            val failed = runCatching { repo.retry(original) }
            assertTrue(failed.isFailure, "首次 HTTP 404 必须导致重试失败")
            assertEquals(DownloadStatus.Failed, historyRepo.getAllTasks().single().status)
            val retried = withTimeout(5_000) { repo.retry(original) }
            assertEquals(DownloadStatus.Success, retried.status)
        }
        assertEquals(2, attempts.get(), "失败后再次重试必须真正发起请求，而不是被旧占用拒绝")
        val rows = historyRepo.getAllTasks()
        assertEquals(1, rows.size)
        assertEquals(original.id, rows.single().id)
        assertEquals(DownloadStatus.Success, rows.single().status)
    }

    @Test
    fun `downloadAllPages missing page original metadata fails only that page and preserves finished pages`() = runBlocking {
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    requests.incrementAndGet()
                    val png = request.url.encodedPath.substringAfterLast("_p").substringBefore(".").toInt()
                    val bytes = byteArrayOf(9, png.toByte(), 7)
                    respond(
                        content = ByteReadChannel(bytes),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, bytes.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        fun page(p: Int): MetaPage {
            val url = "https://i.pximg.net/img-original/img/888012_p$p.png"
            return MetaPage(imageUrls = MetaPageImageUrls(url, url, url, url))
        }
        val illust = createDummyIllust(id = 888012L).copy(
            pageCount = 3,
            metaPages = listOf(page(0), MetaPage(imageUrls = null), page(2)),
        )
        try {
            val tasks = runCatching { repo.downloadAllPages(illust) }.getOrElse { emptyList() }
            assertEquals(
                listOf(DownloadStatus.Success, DownloadStatus.Failed, DownloadStatus.Success),
                tasks.map { it.status },
                "一个缺原图的页必须单独失败，不能丢失另两页已完成的结果",
            )
            assertEquals(listOf(0, 1, 2), tasks.map { it.pageIndex })
            assertEquals(AppErrorKind.DOWNLOAD_FAILED.code, tasks[1].error)
            assertEquals(2, requests.get())
            val rows = historyRepo.getAllTasks(10).associateBy { it.pageIndex }
            assertEquals(listOf(0, 1, 2), rows.keys.sorted())
            assertEquals(DownloadStatus.Success, rows.getValue(0).status)
            assertEquals(DownloadStatus.Failed, rows.getValue(1).status)
            assertEquals(DownloadStatus.Success, rows.getValue(2).status)
            assertTrue(rows.getValue(1).fileName.isNotBlank(), "失败页仍需留下可供用户识别的历史记录")
            assertEquals(emptyList(), historyRepo.getActiveTasks(), "全部页结束后不能残留 Downloading 历史")
        } finally {
            client.close()
        }
    }

    @Test
    fun `download missing single original metadata returns stable failed task instead of throwing to page`() = runBlocking {
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine { addHandler { _ -> requests.incrementAndGet(); error("missing original metadata must not issue HTTP") } }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val illust = createDummyIllust(id = 888013L).copy(metaSinglePage = null, pageCount = 1)
        try {
            val task = runCatching { repo.download(illust, pageIndex = 0) }.getOrNull()
            assertEquals(DownloadStatus.Failed, task?.status, "缺少原图 URL 必须返回失败任务供 UI 反馈")
            assertEquals(AppErrorKind.DOWNLOAD_FAILED.code, task?.error)
            assertEquals(0, requests.get())
            val rows = historyRepo.getAllTasks(10)
            assertEquals(1, rows.size)
            assertEquals(DownloadStatus.Failed, rows.single().status)
            assertEquals(888013L, rows.single().illustId)
        } finally {
            client.close()
        }
    }

    @Test
    fun `下载文件已保存但成功历史回写失败时仍返回成功且不把记录改报失败`() = runBlocking {
        driver.execute(
            null,
            "CREATE TRIGGER reject_task_success BEFORE INSERT ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated completed history write failure'); END",
            0,
        )
        driver.execute(
            null,
            "CREATE TRIGGER reject_task_success_update BEFORE UPDATE OF status ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated completed history update failure'); END",
            0,
        )
        val payload = byteArrayOf(17, 23, 42, 99)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertTrue(request.url.encodedPath.endsWith("/history_failure_single.jpg"))
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val illust = illustWithUrl("https://i.pximg.net/history_failure_single.jpg").copy(id = 888101L)
        try {
            val task = repo.download(illust, pageIndex = 0)
            assertEquals(DownloadStatus.Success, task.status, "文件已落盘后历史回写失败不能把结果改报为下载失败")
            assertTrue(task.error.isNullOrBlank(), "成功任务不应携带下载失败错误码")
            val saved = tempDir.walkTopDown().filter { it.isFile && it.name == "888101_p0.jpg" }.firstOrNull()
                ?: fail("文件必须已经实际保存")
            assertContentEquals(payload, saved.readBytes())
            val history = historyRepo.getAllTasks(10).single()
            assertEquals(DownloadStatus.Downloading, history.status, "成功回写失败不能转而把已保存记录写成 Failed")
            assertEquals(888101L, history.illustId)
            assertTrue(tempFileLeftovers().isEmpty(), "成功后不得残留下载临时文件")
        } finally {
            client.close()
        }
    }

    @Test
    fun `成功历史暂时无法写入时启动对账恢复成功状态`() = runBlocking {
        driver.execute(
            null,
            "CREATE TRIGGER reject_task_success BEFORE INSERT ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated completed history write failure'); END",
            0,
        )
        driver.execute(
            null,
            "CREATE TRIGGER reject_task_success_update BEFORE UPDATE OF status ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated completed history update failure'); END",
            0,
        )
        val payload = byteArrayOf(13, 29, 47, 83)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val journalDirectory = File(tempDir, "download-completion-journal")
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
            completionJournal = DownloadCompletionJournal(journalDirectory),
            startupRecovery = CompletableDeferred(Unit),
        )

        try {
            val task = repo.download(
                illustWithUrl("https://i.pximg.net/history_recovery.jpg").copy(id = 888103L),
                pageIndex = 0,
            )
            assertEquals(DownloadStatus.Success, task.status)
            val saved = tempDir.walkTopDown()
                .filter { it.isFile && it.name == "888103_p0.jpg" }
                .firstOrNull()
                ?: fail("成功结果必须对应已落盘的作品文件")
            assertContentEquals(
                payload,
                saved.readBytes(),
                "成功结果必须对应已落盘的作品文件",
            )
            assertEquals(DownloadStatus.Downloading, historyRepo.getAllTasks(10).single().status)
            assertEquals(1, journalDirectory.listFiles()?.count { it.name.endsWith(".completion") } ?: 0)

            driver.execute(null, "DROP TRIGGER reject_task_success", 0)
            driver.execute(null, "DROP TRIGGER reject_task_success_update", 0)
            recoverInterruptedDownloadTasks(
                driver = driver,
                historyRepository = historyRepo,
                completionJournal = DownloadCompletionJournal(journalDirectory),
            )

            assertEquals(
                DownloadStatus.Success,
                historyRepo.getAllTasks(10).single().status,
                "启动恢复应重放已落盘的成功结果，而不是将其误标为 Failed",
            )
            assertTrue(journalDirectory.listFiles().orEmpty().isEmpty(), "成功历史回写后应清理已消费日志")
        } finally {
            client.close()
        }
    }

    @Test
    fun `启动恢复未完成时新下载等待且不创建中断历史`() = runBlocking {
        val recoveryReady = CompletableDeferred<Unit>()
        val requestStarted = CompletableDeferred<Unit>()
        val payload = byteArrayOf(5, 12, 21)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requestStarted.complete(Unit)
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
            completionJournal = null,
            startupRecovery = recoveryReady,
        )
        val download = async {
            repo.download(
                illustWithUrl("https://i.pximg.net/startup_gate.jpg").copy(id = 888104L),
                pageIndex = 0,
            )
        }

        try {
            assertEquals(null, withTimeoutOrNull(100) { requestStarted.await() })
            assertTrue(historyRepo.getAllTasks(10).isEmpty(), "恢复结束前不得写入会被对账误伤的新任务")

            recoveryReady.complete(Unit)

            assertEquals(DownloadStatus.Success, withTimeout(5_000) { download.await() }.status)
            assertTrue(requestStarted.isCompleted, "恢复结束后下载应正常开始")
        } finally {
            recoveryReady.complete(Unit)
            client.close()
        }
    }

    @Test
    fun `重试文件已保存但成功历史回写失败时拒绝旧状态重复重试`() = runBlocking {
        driver.execute(
            null,
            "CREATE TRIGGER reject_retry_success BEFORE INSERT ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated retry history write failure'); END",
            0,
        )
        driver.execute(
            null,
            "CREATE TRIGGER reject_retry_success_update BEFORE UPDATE OF status ON task WHEN NEW.status = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'simulated retry history update failure'); END",
            0,
        )
        val firstPayload = byteArrayOf(31, 41, 59)
        val requests = java.util.concurrent.atomic.AtomicInteger(0)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertTrue(request.url.encodedPath.endsWith("/history_failure_retry.jpg"))
                    requests.incrementAndGet()
                    respond(
                        content = ByteReadChannel(firstPayload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, firstPayload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0,
                illustId = 888102L,
                pageIndex = 0,
                title = "Retry history failure",
                userName = "ArtistA",
                remoteUrl = "https://i.pximg.net/history_failure_retry.jpg",
                fileName = "888102_p0.jpg",
                status = DownloadStatus.Failed,
                sanityLevel = 2,
                userId = 7890L,
                medium = "https://i.pximg.net/med.jpg",
            ),
        )
        try {
            val firstResult = runCatching { repo.retry(original) }
            val firstTask = firstResult.getOrNull()
            assertEquals(DownloadStatus.Success, firstTask?.status, "重试文件保存后不能因历史回写失败向上报下载失败")
            val saved = tempDir.walkTopDown().filter { it.isFile && it.name == "888102_p0.jpg" }.firstOrNull()
                ?: fail("重试文件必须已经实际保存")
            assertContentEquals(firstPayload, saved.readBytes())
            val afterFailure = historyRepo.getAllTasks(10).single()
            assertEquals(original.id, afterFailure.id, "重试不得新增或替换原历史行")
            assertEquals(DownloadStatus.Downloading, afterFailure.status, "回写失败不能将已保存文件误记为 Failed")

            driver.execute(null, "DROP TRIGGER reject_retry_success", 0)
            driver.execute(null, "DROP TRIGGER reject_retry_success_update", 0)
            assertFailsWith<IllegalStateException> { repo.retry(original) }
            assertEquals(1, requests.get(), "成功历史回写失败后，过期状态快照不得触发重复下载")
            assertContentEquals(firstPayload, saved.readBytes())
            val recovered = historyRepo.getAllTasks(10).single()
            assertEquals(original.id, recovered.id)
            assertEquals(DownloadStatus.Downloading, recovered.status)
            assertTrue(tempFileLeftovers().isEmpty(), "重试结束后不得残留临时文件")
        } finally {
            client.close()
        }
    }

    @Test
    fun `通知发送失败不把已保存的成功下载改报为失败`() = runBlocking {
        val payload = byteArrayOf(11, 23, 37, 41, 59)
        stubBody = payload
        stubDeclaredLength = payload.size.toLong()
        val sink = FaultingNotificationSink(failProgress = { _, _ -> true }, failFinished = true)
        val repo = newCappedDownloadRepo(maxBytes = 1_000L, notifier = sink)
        val illust = illustWithUrl("https://i.pximg.net/notify_success.jpg")
            .copy(id = 777301L, title = "Notification Success")

        val attempt = runCatching { repo.download(illust, pageIndex = 0) }
        assertTrue(attempt.isSuccess, "通知异常不得中止下载或改变结果，实际: ${attempt.exceptionOrNull()}")
        val task = attempt.getOrThrow()
        assertEquals(DownloadStatus.Success, task.status)
        assertEquals(listOf("progress:777301:0/1", "finished:777301:1:0"), sink.recordedCalls())
        val saved = tempDir.walkTopDown().filter { it.isFile && it.name == "777301_p0.jpg" }.firstOrNull()
            ?: fail("通知失败时下载文件仍必须实际落盘")
        assertContentEquals(payload, saved.readBytes())
        val recorded = historyRepo.getAllTasks().single { it.illustId == 777301L }
        assertTrue(recorded.id > 0L)
        assertEquals(DownloadStatus.Success, recorded.status)
        assertTrue(tempFileLeftovers().isEmpty(), "通知失败不得导致下载临时文件残留")
    }

    @Test
    fun `失败通知异常不覆盖原下载错误且仍写入Failed终态和任务事件`() = runBlocking {
        val sink = FaultingNotificationSink(failFinished = true)
        val repo = newCappedDownloadRepo(maxBytes = 1_000L, notifier = sink)
        val illust = illustWithUrl(unreachableUrl).copy(id = 777302L, title = "Notification Failure")
        val events = async(start = CoroutineStart.UNDISPATCHED) { repo.taskEventFlow.take(2).toList() }

        val outcome = runCatching { repo.download(illust, pageIndex = 0) }
        assertTrue(outcome.isSuccess, "失败收尾的通知异常不得替换原业务失败结果，实际: ${outcome.exceptionOrNull()}")
        val task = outcome.getOrThrow()
        assertEquals(DownloadStatus.Failed, task.status)
        assertEquals(AppErrorKind.DOWNLOAD_FAILED.code, task.error)
        assertEquals(listOf("progress:777302:0/1", "finished:777302:0:1"), sink.recordedCalls())
        val recorded = historyRepo.getAllTasks().single { it.illustId == 777302L }
        assertEquals(DownloadStatus.Failed, recorded.status, "通知抛错不得让失败任务停留在Downloading")
        assertEquals(2, withTimeout(5_000L) { events.await() }.size, "Downloading与Failed应各通知一次任务刷新")
        assertTrue(tempFileLeftovers().isEmpty(), "失败通知抛错后仍必须清理临时文件")
    }

    @Test
    fun `取消通知异常不覆盖协程取消且仍写入Failed终态`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val blockingClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val sink = FaultingNotificationSink(failCancel = true)
        val repo = DownloadRepository(
            httpClient = blockingClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            notifier = sink,
            settingsRepository = settingsRepo,
        )
        val illust = illustWithUrl("https://i.pximg.net/notify_cancel.jpg").copy(id = 777303L)
        val thrown = CompletableDeferred<Throwable?>()
        blockingClient.use {
            withTimeout(5_000L) {
                val job = launch {
                    try {
                        repo.download(illust, pageIndex = 0)
                        thrown.complete(null)
                    } catch (error: Throwable) {
                        thrown.complete(error)
                    }
                }
                started.await()
                job.cancelAndJoin()
                val failure = thrown.await()
                assertTrue(failure is CancellationException, "取消通知失败不得替换原CancellationException，实际: $failure")
            }
        }
        assertEquals(listOf("progress:777303:0/1", "cancel:777303"), sink.recordedCalls())
        val recorded = historyRepo.getAllTasks().single { it.illustId == 777303L }
        assertEquals(DownloadStatus.Failed, recorded.status, "取消失败任务即使清理通知异常也必须写入Failed")
        assertTrue(tempFileLeftovers().isEmpty(), "取消失败任务仍必须清理临时文件")
    }

    @Test
    fun `批量下载所有进度与结束通知失败仍保存全部页面并返回聚合结果`() = runBlocking {
        settingsRepo.maxRunningTask = 1
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val pageTag = request.url.encodedPath.substringAfterLast("/").encodeToByteArray()
                    respond(
                        content = ByteReadChannel(pageTag),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, pageTag.size.toString()),
                    )
                }
            }
        }
        val sink = FaultingNotificationSink(
            failProgress = { current, _ -> current > 0 },
            failFinished = true,
        )
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            notifier = sink,
            settingsRepository = settingsRepo,
        )
        val pages = (0 until 3).map { p ->
            val url = "https://i.pximg.net/img-original/img/777304_p$p.jpg"
            MetaPage(imageUrls = MetaPageImageUrls(squareMedium = url, medium = url, large = url, original = url))
        }
        val illust = createDummyIllust(id = 777304L, title = "Notification Batch").copy(pageCount = 3, metaPages = pages)
        client.use {
            val attempt = runCatching { repo.downloadAllPages(illust) }
            assertTrue(attempt.isSuccess, "页级进度或聚合完成通知异常不得丢失批量结果，实际: ${attempt.exceptionOrNull()}")
            val tasks = attempt.getOrThrow()
            assertEquals(listOf(0, 1, 2), tasks.map { it.pageIndex })
            assertTrue(tasks.all { it.status == DownloadStatus.Success }, "各页通知均失败时仍应全部成功: ${tasks.map { it.status }}")
            assertEquals(listOf("progress:777304:0/3", "progress:777304:1/3", "progress:777304:2/3", "progress:777304:3/3", "finished:777304:3:0"), sink.recordedCalls())
            val recorded = historyRepo.getAllTasks().filter { it.illustId == 777304L }
            assertEquals(3, recorded.size)
            assertTrue(recorded.all { it.status == DownloadStatus.Success })
            val saved = tempDir.walkTopDown().filter { it.isFile && it.name.startsWith("777304_p") }.associate { it.name to it.readText() }
            assertEquals(mapOf("777304_p0.jpg" to "777304_p0.jpg", "777304_p1.jpg" to "777304_p1.jpg", "777304_p2.jpg" to "777304_p2.jpg"), saved)
            assertTrue(tempFileLeftovers().isEmpty(), "批量通知异常不得留下临时文件")
        }
    }

    @Test
    fun `批量下载取消时清理通知异常不替换原取消且各页写入Failed`() = runBlocking {
        settingsRepo.maxRunningTask = 2
        val startedRequests = java.util.concurrent.atomic.AtomicInteger(0)
        val bothStarted = CompletableDeferred<Unit>()
        val blockingClient = HttpClient(MockEngine) {
            engine {
                addHandler { _ ->
                    if (startedRequests.incrementAndGet() == 2) bothStarted.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val sink = FaultingNotificationSink(failCancel = true)
        val repo = DownloadRepository(
            httpClient = blockingClient,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            notifier = sink,
            settingsRepository = settingsRepo,
        )
        val pages = (0 until 2).map { p ->
            val url = "https://i.pximg.net/img-original/img/777305_p$p.jpg"
            MetaPage(imageUrls = MetaPageImageUrls(squareMedium = url, medium = url, large = url, original = url))
        }
        val illust = createDummyIllust(id = 777305L, title = "Notification Batch Cancel").copy(pageCount = 2, metaPages = pages)
        val thrown = CompletableDeferred<Throwable?>()
        blockingClient.use {
            withTimeout(5_000L) {
                val job = launch {
                    try {
                        repo.downloadAllPages(illust)
                        thrown.complete(null)
                    } catch (error: Throwable) {
                        thrown.complete(error)
                    }
                }
                bothStarted.await()
                job.cancelAndJoin()
                val failure = thrown.await()
                assertTrue(failure is CancellationException, "聚合取消通知失败必须保留CancellationException，实际: $failure")
            }
        }
        assertEquals(listOf("progress:777305:0/2", "cancel:777305"), sink.recordedCalls())
        val recorded = historyRepo.getAllTasks().filter { it.illustId == 777305L }
        assertEquals(2, recorded.size)
        assertTrue(recorded.all { it.status == DownloadStatus.Failed }, "各页必须结束为Failed: ${recorded.map { it.status }}")
        assertTrue(tempFileLeftovers().isEmpty(), "批量取消后不得残留临时文件")
    }

    @Test
    fun `静默重试不调用系统通知器且在失败时保留原记录`() = runBlocking {
        val sink = FaultingNotificationSink(failProgress = { _, _ -> true }, failFinished = true, failCancel = true)
        val repo = newCappedDownloadRepo(maxBytes = 1_000L, notifier = sink)
        val original = historyRepo.saveTask(
            DownloadTaskHistory(
                id = 0, illustId = 777306L, pageIndex = 0, title = "Silent Retry", userName = "ArtistA",
                remoteUrl = unreachableUrl, fileName = "777306_p0.jpg", status = DownloadStatus.Failed,
            ),
        )
        val attempt = runCatching { repo.retry(original) }
        assertTrue(attempt.isFailure, "重试不可达原图必须仍报告原失败")
        assertTrue(sink.recordedCalls().isEmpty(), "重试保持静默，不得调用系统进度、完成或取消通知: ${sink.recordedCalls()}")
        val recorded = historyRepo.getAllTasks().single { it.illustId == 777306L }
        assertEquals(original.id, recorded.id)
        assertEquals(DownloadStatus.Failed, recorded.status)
    }

    @Test
    fun `新建历史已执行时取消下载仍释放占用并把提交的记录标为Failed`() = runBlocking {
        val inserted = CountDownLatch(1)
        val allowInsertReturn = CountDownLatch(1)
        val gatedDriver = object : SqlDriver by driver {
            override fun execute(
                identifier: Int?,
                sql: String,
                parameters: Int,
                binders: ((SqlPreparedStatement) -> Unit)?,
            ): QueryResult<Long> {
                val result = driver.execute(identifier, sql, parameters, binders)
                if (sql.contains("INSERT OR REPLACE INTO task", ignoreCase = true)) {
                    inserted.countDown()
                    check(allowInsertReturn.await(5, TimeUnit.SECONDS)) { "等待释放新建事务超时" }
                }
                return result
            }
        }
        val gatedHistory = DownloadHistoryRepository(gatedDriver)
        val networkStarted = CompletableDeferred<Unit>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    networkStarted.complete(Unit)
                    awaitCancellation()
                }
            }
        }
        val gatedRepo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = gatedHistory,
            settingsRepository = settingsRepo,
        )
        val illust = illustWithUrl("https://i.pximg.net/cancel_during_history.jpg").copy(id = 777401L)
        val observed = CompletableDeferred<Throwable?>()
        val job = launch(Dispatchers.Default) {
            try {
                gatedRepo.download(illust, pageIndex = 0)
                observed.complete(null)
            } catch (failure: Throwable) {
                observed.complete(failure)
            }
        }
        try {
            withTimeout(5_000L) {
                client.use {
                    assertTrue(inserted.await(5, TimeUnit.SECONDS), "新任务必须先实际执行历史 INSERT")
                    job.cancel()
                    allowInsertReturn.countDown()
                    val failure = observed.await()
                    assertTrue(failure is CancellationException, "取消必须原样传播，实际=$failure")
                }
            }
        } finally {
            allowInsertReturn.countDown()
            job.cancelAndJoin()
        }
        val recorded = historyRepo.getAllTasks().filter { it.illustId == 777401L }
        assertEquals(1, recorded.size, "取消前已提交的一行历史不得丢失或被重复插入")
        assertEquals(DownloadStatus.Failed, recorded.single().status, "新建记录已执行后取消仍必须结束为 Failed")
        val leftovers = tempFileLeftovers()
        deleteTempLeftovers(leftovers)
        assertTrue(leftovers.isEmpty(), "取消发生在历史创建阶段也不得残留下载临时文件，实际=$leftovers")
        assertFalse(networkStarted.isCompleted, "取消后不得再发起原图网络请求")
    }

    @Test
    fun `删除在途下载历史后保存仍完成且成功终态不得把记录重新插回列表`() = runBlocking {
        val requestStarted = CompletableDeferred<Unit>()
        val releaseResponse = CompletableDeferred<Unit>()
        val payload = byteArrayOf(14, 15, 92, 65, 35)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertTrue(request.url.encodedPath.endsWith("/delete_inflight_history.jpg"))
                    requestStarted.complete(Unit)
                    releaseResponse.await()
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val illust = illustWithUrl("https://i.pximg.net/delete_inflight_history.jpg").copy(id = 888301L, title = "Delete in-flight history")
        try {
            val pending = async { repo.download(illust, pageIndex = 0) }
            withTimeout(5_000) { requestStarted.await() }
            val active = historyRepo.getAllTasks().single { it.illustId == 888301L }
            assertEquals(DownloadStatus.Downloading, active.status)

            historyRepo.deleteTask(active.id)
            assertTrue(historyRepo.getAllTasks().none { it.id == active.id }, "删除后列表应立即不再包含活动记录")
            releaseResponse.complete(Unit)
            val result = withTimeout(5_000) { pending.await() }
            assertEquals(DownloadStatus.Success, result.status, "在途保存应正常完成，迟到终态不得改变已经返回的下载结果")
            val saved = tempDir.walkTopDown().filter { it.isFile && it.name == "888301_p0.jpg" }.firstOrNull()
                ?: fail("在途保存完成后文件应已实际落盘")
            assertContentEquals(payload, saved.readBytes())
            assertTrue(
                historyRepo.getAllTasks().none { it.id == active.id || it.illustId == 888301L },
                "用户已删除的在途历史不得被随后成功的终态重新插回: ${historyRepo.getAllTasks().map { it.id to it.status }}",
            )
        } finally {
            releaseResponse.complete(Unit)
            client.close()
        }
    }

    @Test
    fun `多页批量下载期间调高并发上限应立即放行等待中的下一页`() = runBlocking {
        settingsRepo.maxRunningTask = 1
        val firstStarted = CompletableDeferred<Unit>()
        val nextStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val payload = byteArrayOf(40, 41, 42, 43)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    when {
                        request.url.encodedPath.endsWith("/batch_raise_p0.jpg") -> {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                        }
                        request.url.encodedPath.endsWith("/batch_raise_p1.jpg") -> nextStarted.complete(Unit)
                        else -> error("unexpected request path: ${request.url.encodedPath}")
                    }
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val pages = listOf("batch_raise_p0.jpg", "batch_raise_p1.jpg").map { file ->
            val url = "https://i.pximg.net/$file"
            MetaPage(imageUrls = MetaPageImageUrls(squareMedium = url, medium = url, large = url, original = url))
        }
        val illust = createDummyIllust(id = 777410L, title = "Batch Raise").copy(pageCount = 2, metaPages = pages)
        client.use {
            val batch = async { repo.downloadAllPages(illust) }
            var nextStartedBeforeRelease = false
            try {
                withTimeout(5_000) { firstStarted.await() }
                delay(100)
                settingsRepo.maxRunningTask = 2
                nextStartedBeforeRelease = withTimeoutOrNull(2_000) { nextStarted.await() } != null
            } finally {
                releaseFirst.complete(Unit)
            }
            val tasks = withTimeout(5_000) { batch.await() }
            assertEquals(listOf(DownloadStatus.Success, DownloadStatus.Success), tasks.map { it.status }, "等待页最终都应保存成功")
            assertTrue(nextStartedBeforeRelease, "调高并发上限后等待中的批量页面必须立即开始，实际 tasks=${tasks.map { it.status }}")
        }
    }

    @Test
    fun `多页批量下载期间提高多个名额应同时放行全部等待页`() = runBlocking {
        settingsRepo.maxRunningTask = 2
        val entered = java.util.concurrent.atomic.AtomicInteger(0)
        val laterEntered = java.util.concurrent.atomic.AtomicInteger(0)
        val releaseA = CompletableDeferred<Unit>()
        val releaseB = CompletableDeferred<Unit>()
        val payload = byteArrayOf(50, 51, 52)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val ticket = entered.incrementAndGet()
                    when (ticket) {
                        1 -> releaseA.await()
                        2 -> releaseB.await()
                        else -> laterEntered.incrementAndGet()
                    }
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repo = DownloadRepository(
            httpClient = client,
            saver = TempDirIllustSaver(tempDir),
            historyRepository = historyRepo,
            settingsRepository = settingsRepo,
        )
        val pages = (0 until 4).map { index ->
            val url = "https://i.pximg.net/batch_raise_multi_p$index.jpg"
            MetaPage(imageUrls = MetaPageImageUrls(squareMedium = url, medium = url, large = url, original = url))
        }
        val illust = createDummyIllust(id = 777411L, title = "Batch Raise Multiple").copy(pageCount = 4, metaPages = pages)
        client.use {
            val batch = async { repo.downloadAllPages(illust) }
            var laterStartedBeforeRelease = 0
            try {
                withTimeout(5_000) { while (entered.get() < 2) yield() }
                settingsRepo.maxRunningTask = 4
                withTimeoutOrNull(2_000) { while (laterEntered.get() < 2) yield() }
                laterStartedBeforeRelease = laterEntered.get()
            } finally {
                releaseA.complete(Unit)
                releaseB.complete(Unit)
            }
            val tasks = withTimeout(5_000) { batch.await() }
            assertEquals(List(4) { DownloadStatus.Success }, tasks.map { it.status }, "四个页面最终都应保存成功")
            assertEquals(2, laterStartedBeforeRelease, "新增的两个并发名额必须同时放行等待在批量门控中的页面")
        }
    }
}

private class FaultingNotificationSink(
    private val failProgress: (current: Int, total: Int) -> Boolean = { _, _ -> false },
    private val failFinished: Boolean = false,
    private val failCancel: Boolean = false,
) : DownloadNotificationSink {
    private val calls = java.util.Collections.synchronizedList(mutableListOf<String>())

    fun recordedCalls(): List<String> = synchronized(calls) { calls.toList() }

    override fun notifyProgress(id: Long, title: String, current: Int, total: Int) {
        calls += "progress:$id:$current/$total"
        if (failProgress(current, total)) throw IOException("simulated notification progress failure id=$id")
    }

    override fun notifyFinished(id: Long, title: String, successCount: Int, failedCount: Int) {
        calls += "finished:$id:$successCount:$failedCount"
        if (failFinished) throw IOException("simulated notification finished failure id=$id")
    }

    override fun cancel(id: Long) {
        calls += "cancel:$id"
        if (failCancel) throw IOException("simulated notification cancel failure id=$id")
    }
}
