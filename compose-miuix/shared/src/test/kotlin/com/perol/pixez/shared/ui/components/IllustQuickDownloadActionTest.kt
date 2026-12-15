package com.perol.pixez.shared.ui.components

import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.IllustRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TempDirIllustSaver
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IllustQuickDownloadActionTest {
    private fun ugoiraIllust(id: Long): Illust = Illust(
        id = id, title = "Quick ugoira $id", type = "ugoira",
        imageUrls = ImageUrls("https://i.pximg.net/sq.jpg", "https://i.pximg.net/med.jpg", "https://i.pximg.net/large.jpg"),
        caption = "", restrict = 0,
        user = IllustUser(id = 42L, name = "Artist", account = "artist", profileImageUrls = IllustProfileImageUrls(""), isFollowed = false),
        tags = emptyList(), tools = emptyList(), createDate = "2026-01-01", pageCount = 1,
        width = 1000, height = 1000, sanityLevel = 2, xRestrict = 0, series = null,
        metaSinglePage = null, metaPages = emptyList(), totalView = 1, totalBookmarks = 0,
        isBookmarked = false, visible = true, isMuted = false, illustAIType = 0, illustBookStyle = 0,
    )

    private fun tempWorkDir(): Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pixez_quick_download_${Random.nextLong()}"

    private fun downloadRepository(storePath: Path): DownloadRepository {
        val settings = SettingsRepository(InMemorySettings())
        settings.storePath = storePath.toString()
        return DownloadRepository(saver = TempDirIllustSaver(File(storePath.toString())), settingsRepository = settings)
    }

    private fun jsonClient(engine: MockEngine): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
    }

    @Test
    fun `successful cached ugoira quick download returns true without reporting an error`() = runBlocking {
        val illust = ugoiraIllust(988017L)
        val workDir = tempWorkDir()
        FileSystem.SYSTEM.createDirectory(workDir, mustCreate = true)
        val cacheZip = workDir / "cached.zip"
        FileSystem.SYSTEM.write(cacheZip) { writeUtf8("PK_QUICK_UGOIRA") }
        val framesDir = workDir / "frames"
        UgoiraSessionCache.put(illust.id, UgoiraReadySession(
            provider = UgoiraFrameProvider(emptyList(), framesDir), tempZipPath = cacheZip,
            framesDir = framesDir, zipUrl = "https://i.pximg.net/img-zip-ugoira/v1/988017.zip",
        ))
        val apiClient = HttpClient()
        val downloadClient = HttpClient()
        val failures = mutableListOf<Throwable>()
        try {
            val completed = downloadIllustFromQuickAction(
                illust, IllustRepository(apiClient, downloadClient, SettingsRepository(InMemorySettings())),
                downloadRepository(workDir),
            ) { failures += it }
            assertTrue(completed)
            assertTrue(failures.isEmpty())
            val storedFiles = workDir.toFile().walk().filter { it.isFile }.map { it.name }.toList()
            assertTrue(storedFiles.any { it != "cached.zip" }, "应经真实保存链路生成目标文件: $storedFiles")
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(workDir) }
            apiClient.close()
            downloadClient.close()
        }
    }

    @Test
    fun `ordinary metadata failure is reported once by quick ugoira download`() = runBlocking {
        val illust = ugoiraIllust(988018L)
        val workDir = tempWorkDir()
        FileSystem.SYSTEM.createDirectory(workDir, mustCreate = true)
        val calls = AtomicInteger(0)
        val engine = MockEngine {
            calls.incrementAndGet()
            respond("not-json", HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
        }
        val apiClient = jsonClient(engine)
        val downloadClient = HttpClient()
        val failures = mutableListOf<Throwable>()
        try {
            val completed = downloadIllustFromQuickAction(
                illust, IllustRepository(apiClient, downloadClient, SettingsRepository(InMemorySettings())), downloadRepository(workDir),
            ) { failures += it }
            assertFalse(completed)
            assertEquals(1, failures.size)
            assertFalse(failures.single() is CancellationException)
            assertEquals(1, calls.get())
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(workDir) }
            apiClient.close()
            downloadClient.close()
        }
    }

    @Test
    fun `cancellation during quick ugoira metadata request propagates without error feedback`() = runBlocking {
        val illust = ugoiraIllust(988019L)
        val workDir = tempWorkDir()
        FileSystem.SYSTEM.createDirectory(workDir, mustCreate = true)
        val started = CompletableDeferred<Unit>()
        val observed = CompletableDeferred<Throwable?>()
        val engine = MockEngine {
            started.complete(Unit)
            awaitCancellation()
        }
        val apiClient = jsonClient(engine)
        val downloadClient = HttpClient()
        val failures = AtomicInteger(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val job = scope.launch {
                val outcome = runCatching {
                    downloadIllustFromQuickAction(
                        illust, IllustRepository(apiClient, downloadClient, SettingsRepository(InMemorySettings())), downloadRepository(workDir),
                    ) { failures.incrementAndGet() }
                }
                observed.complete(outcome.exceptionOrNull())
            }
            withTimeout(5_000) { started.await() }
            job.cancelAndJoin()
            assertTrue(withTimeout(5_000) { observed.await() } is CancellationException)
            assertEquals(0, failures.get())
        } finally {
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(workDir) }
            apiClient.close()
            downloadClient.close()
        }
    }
}
