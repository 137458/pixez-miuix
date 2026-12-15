package com.perol.pixez.shared.ui.components

import com.perol.pixez.shared.data.repository.IllustRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.getAppCacheDirectory
import com.perol.pixez.shared.testutil.InMemorySettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import okio.FileSystem
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 同一作品的内嵌播放器与全屏查看器可能同时从空缓存开始加载动图。
 * 通过真实元数据/下载仓库与异步文件写入验证：加载必须合并为一次任务，
 * 后续调用等待并复用首个就绪会话，不能在共享临时路径上重复下载和解包。
 */
class UgoiraSessionConcurrencyTest {

    private fun zipBytes(frames: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            repeat(frames) { index ->
                zip.putNextEntry(ZipEntry("%06d.jpg".format(index)))
                zip.write(byteArrayOf(30, 31, index.toByte()))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun metadataJson(frames: Int): String {
        val frameJson = (0 until frames).joinToString(",") { index ->
            val fileName = "%06d.jpg".format(index)
            """{"file":"$fileName","delay":80}"""
        }
        return """{"ugoira_metadata":{"zip_urls":{"medium":"https://i.pximg.net/img-zip-ugoira/v1/889001.zip"},"frames":[$frameJson]}}"""
    }

    private suspend fun loadConcurrently(illustId: Long, callers: Int, frames: Int): Unit = coroutineScope {
        val downloadCount = AtomicInteger(0)
        val firstDownloadStarted = CompletableDeferred<Unit>()
        val releaseFirstDownload = CompletableDeferred<Unit>()
        val payload = zipBytes(frames)
        val metadataClient = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true })
            }
            engine {
                addHandler { request ->
                    assertTrue(request.url.encodedPath.endsWith("/v1/ugoira/metadata"), "意外请求路径=${request.url.encodedPath}")
                    respond(metadataJson(frames), HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
                }
            }
        }
        val downloadClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertTrue(request.url.encodedPath.endsWith("/img-zip-ugoira/v1/889001.zip"), "意外下载路径=${request.url.encodedPath}")
                    if (downloadCount.getAndIncrement() == 0) {
                        firstDownloadStarted.complete(Unit)
                        releaseFirstDownload.await()
                    }
                    respond(
                        content = ByteReadChannel(payload),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
                    )
                }
            }
        }
        val repository = IllustRepository(
            apiClient = metadataClient,
            downloadClient = downloadClient,
            settingsRepository = SettingsRepository(InMemorySettings()),
        )
        val cacheDir = getAppCacheDirectory()
        val tempZip = cacheDir / "ugoira_temp_${illustId}.zip"
        val framesDir = cacheDir / "ugoira_frames_${illustId}"
        fun cleanupFiles() {
            runCatching { FileSystem.SYSTEM.delete(tempZip, mustExist = false) }
            runCatching { FileSystem.SYSTEM.deleteRecursively(framesDir, mustExist = false) }
        }
        UgoiraSessionCache.clear()
        cleanupFiles()
        val first = async { loadUgoiraSession(illustId, repository, onStage = {}) }
        val followers = mutableListOf<kotlinx.coroutines.Deferred<UgoiraReadySession?>>()
        try {
            withTimeout(5_000) { firstDownloadStarted.await() }
            repeat(callers - 1) { followers += async { loadUgoiraSession(illustId, repository, onStage = {}) } }
            // 旧实现会让后续调用再次进入 MockEngine 下载；新实现应复用唯一在途加载，观察窗口内不得新增请求。
            withTimeoutOrNull(350) { while (downloadCount.get() < callers) yield() }
            releaseFirstDownload.complete(Unit)
            val sessions = withTimeout(10_000) { (listOf(first) + followers).awaitAll() }
            assertTrue(sessions.all { it != null }, "所有并发调用最终都应取得同一就绪会话")
            assertSame(sessions.first(), sessions[1], "同一作品并发加载的后续调用必须复用首个会话实例")
            assertTrue(sessions.all { it === sessions.first() }, "所有并发调用都必须指向同一动图会话")
            assertEquals(1, downloadCount.get(), "同一作品并发加载只应下载并解包一次，实际下载次数=${downloadCount.get()}")
        } finally {
            releaseFirstDownload.complete(Unit)
            withTimeoutOrNull(5_000) { (listOf(first) + followers).joinAll() }
            UgoiraSessionCache.clear()
            cleanupFiles()
            metadataClient.close()
            downloadClient.close()
        }
    }

    @Test
    fun `同一作品两个视图同时加载只下载一次并共享同一动图会话`() = runBlocking {
        loadConcurrently(illustId = 8894101L, callers = 2, frames = 2)
    }

    @Test
    fun `同一作品三个并发调用只下载一次并共享同一动图会话`() = runBlocking {
        loadConcurrently(illustId = 8894102L, callers = 3, frames = 3)
    }
}
