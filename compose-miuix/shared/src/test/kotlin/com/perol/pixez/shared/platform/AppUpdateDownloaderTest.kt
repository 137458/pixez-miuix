package com.perol.pixez.shared.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

// advanceUntilIdle 等测试调度器 API 仍标注 ExperimentalCoroutinesApi。
@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateDownloaderTest {

    /** 与 [asset] 摘要匹配的整包 SHA-256（小写 hex）。 */
    private val digestHex = "a".repeat(64)

    private val asset = UpdateAsset(
        downloadUrl = "https://example.com/app.apk",
        fileName = "app.apk",
        size = 1024L,
        sha256Digest = "sha256:$digestHex",
        releaseTag = "v2.0.0",
    )

    private val nextAsset = asset.copy(
        downloadUrl = "https://example.com/app-next.apk",
        fileName = "app-next.apk",
        releaseTag = "v2.1.0",
    )

    /** 远端未提供可用摘要的资产：无法校验完整性，一律拒绝自动安装（fail-closed）。 */
    private val untrustedAsset = asset.copy(sha256Digest = null)

    @Test
    fun `启动即进入下载态并在完成后进入 Done`() = runTest {
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, onProgress ->
                onProgress(512L, 1024L)
                Result.success("/cache/app.apk")
            },
            sha256OfFile = { "a".repeat(64) },
            deleteFile = { true },
        )

        downloader.start(asset)
        assertIs<UpdateDownloadState.Downloading>(downloader.state.value)

        advanceUntilIdle()
        assertEquals(UpdateDownloadState.Done("/cache/app.apk", asset.identity), downloader.state.value)
    }

    @Test
    fun `有摘要且不一致时删除安装包并进入 Failed`() = runTest {
        var deletedPath: String? = null
        val expected = "a".repeat(64)
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.success("/cache/app.apk") },
            sha256OfFile = { "b".repeat(64) },
            deleteFile = { path ->
                deletedPath = path
                true
            },
        )

        downloader.start(asset.copy(sha256Digest = "sha256:$expected"))
        advanceUntilIdle()

        assertEquals("/cache/app.apk", deletedPath)
        val failed = assertIs<UpdateDownloadState.Failed>(downloader.state.value)
        assertTrue(failed.message.contains("SHA-256"), "失败原因应说明摘要不匹配")
    }

    // 规格变更（R-05，决策 D1 = fail-closed）：原断言的"无摘要 → Done 并保留安装包"已被推翻，
    // 缺摘要时无法确认包完整性，必须删除已下载文件并拒绝自动安装。
    @Test
    fun `缺少摘要时删除安装包并拒绝自动安装`() = runTest {
        var digestCalculated = false
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.success("/cache/app.apk") },
            sha256OfFile = {
                digestCalculated = true
                null
            },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
        )

        downloader.start(untrustedAsset)
        advanceUntilIdle()

        val failed = assertIs<UpdateDownloadState.Failed>(downloader.state.value)
        assertTrue(failed.message.contains("摘要"), "失败原因应说明缺少摘要，实际: ${failed.message}")
        assertEquals(untrustedAsset.identity, failed.target)
        assertEquals(listOf("/cache/app.apk"), deletedPaths, "无法校验的安装包必须删除")
        assertNull(downloader.installPathFor(untrustedAsset))
        assertTrue(!digestCalculated, "无期望摘要时不应白算整包摘要")
    }

    @Test
    fun `传输失败进入 Failed 且可重试成功`() = runTest {
        var attempts = 0
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ ->
                attempts++
                if (attempts == 1) {
                    Result.failure(IllegalStateException("HTTP 500"))
                } else {
                    Result.success("/cache/app.apk")
                }
            },
            sha256OfFile = { "a".repeat(64) },
            deleteFile = { true },
        )

        downloader.start(asset)
        advanceUntilIdle()
        assertIs<UpdateDownloadState.Failed>(downloader.state.value)

        downloader.start(asset)
        advanceUntilIdle()
        assertEquals(UpdateDownloadState.Done("/cache/app.apk", asset.identity), downloader.state.value)
        assertEquals(2, attempts)
    }

    @Test
    fun `下载中重复启动不会新建任务`() = runTest {
        var started = 0
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ ->
                started++
                awaitCancellation()
            },
            sha256OfFile = { null },
            deleteFile = { true },
        )

        downloader.start(asset)
        runCurrent()
        downloader.start(asset)
        assertEquals(1, started)

        downloader.cancel()
        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
    }

    @Test
    fun `取消后回到 Idle 且不再回写完成态`() = runTest {
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> awaitCancellation() },
            sha256OfFile = { null },
            deleteFile = { true },
        )

        downloader.start(asset)
        assertIs<UpdateDownloadState.Downloading>(downloader.state.value)
        downloader.cancel()
        advanceUntilIdle()

        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
    }

    @Test
    fun `切换到新版本时清除旧包，安装目标只认当前版本`() = runTest {
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { url, _, _ ->
                Result.success(if (url == nextAsset.downloadUrl) "/cache/app-next.apk" else "/cache/app.apk")
            },
            sha256OfFile = { digestHex },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = { emptyList() },
        )

        downloader.start(asset)
        advanceUntilIdle()
        assertEquals("/cache/app.apk", downloader.installPathFor(asset))
        assertNull(downloader.installPathFor(nextAsset))

        // 释放更新信息变化：旧完成包必须被删除，状态回到 Idle。
        downloader.syncTarget(nextAsset)
        // 旧包删除在注入的 scope 上异步执行（不阻塞调用线程），等其跑完再断言。
        advanceUntilIdle()
        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
        assertEquals(listOf("/cache/app.apk"), deletedPaths)
        assertNull(downloader.installPathFor(asset))
        downloader.start(nextAsset)
        advanceUntilIdle()
        assertEquals(UpdateDownloadState.Done("/cache/app-next.apk", nextAsset.identity), downloader.state.value)
        assertNull(downloader.installPathFor(asset))
        assertEquals("/cache/app-next.apk", downloader.installPathFor(nextAsset))
    }

    @Test
    fun `Done 后直接 start 新版本也不会沿用旧包`() = runTest {
        val deletedPaths = mutableListOf<String>()
        var requestedUrl: String? = null
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { url, _, _ ->
                requestedUrl = url
                Result.success(if (url == nextAsset.downloadUrl) "/cache/app-next.apk" else "/cache/app.apk")
            },
            sha256OfFile = { digestHex },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
        )

        downloader.start(asset)
        advanceUntilIdle()
        assertEquals(UpdateDownloadState.Done("/cache/app.apk", asset.identity), downloader.state.value)

        downloader.start(nextAsset)
        advanceUntilIdle()
        assertEquals(nextAsset.downloadUrl, requestedUrl)
        assertEquals(UpdateDownloadState.Done("/cache/app-next.apk", nextAsset.identity), downloader.state.value)
        assertEquals(listOf("/cache/app.apk"), deletedPaths)
    }

    @Test
    fun `安装失败后丢弃完成包并允许重新下载`() = runTest {
        var downloaded = 0
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ ->
                downloaded++
                Result.success("/cache/app.apk")
            },
            sha256OfFile = { digestHex },
            deleteFile = { true },
        )

        downloader.start(asset)
        advanceUntilIdle()
        assertEquals("/cache/app.apk", downloader.installPathFor(asset))

        downloader.discardCompletedAfterInstallFailure(asset)
        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
        assertNull(downloader.installPathFor(asset))

        downloader.start(asset)
        advanceUntilIdle()
        assertEquals(2, downloaded)
        assertEquals("/cache/app.apk", downloader.installPathFor(asset))
    }

    @Test
    fun `进程重启后从磁盘恢复完成包并清理半成品`() = runTest {
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.failure(IllegalStateException("不应重新下载")) },
            sha256OfFile = { "a".repeat(64) },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(
                    UpdateFileEntry("/cache/.app.apk.1.part", ".app.apk.1.part", 100L),
                    UpdateFileEntry("/cache/app.apk", "app.apk", 1024L),
                )
            },
        )

        downloader.syncTarget(asset)
        advanceUntilIdle()

        assertEquals(UpdateDownloadState.Done("/cache/app.apk", asset.identity), downloader.state.value)
        assertEquals(listOf("/cache/.app.apk.1.part"), deletedPaths)
        assertEquals("/cache/app.apk", downloader.installPathFor(asset))
    }

    @Test
    fun `恢复完成包时不得误删非当前更新包命名的其它隐藏 part 文件`() = runTest {
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.failure(IllegalStateException("不应重新下载")) },
            sha256OfFile = { "a".repeat(64) },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(
                    UpdateFileEntry("/cache/.app.apk.1.part", ".app.apk.1.part", 100L),
                    UpdateFileEntry("/cache/.user-archive.zip.part", ".user-archive.zip.part", 200L),
                    UpdateFileEntry("/cache/app.apk", "app.apk", 1024L),
                )
            },
        )

        downloader.syncTarget(asset)
        advanceUntilIdle()

        assertEquals(listOf("/cache/.app.apk.1.part"), deletedPaths)
    }

    @Test
    fun `磁盘文件大小不符时不恢复完成态`() = runTest {
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.failure(IllegalStateException("不应重新下载")) },
            sha256OfFile = { null },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(UpdateFileEntry("/cache/app.apk", "app.apk", 512L))
            },
        )

        downloader.syncTarget(asset)
        advanceUntilIdle()

        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
        assertTrue(deletedPaths.isEmpty(), "大小不符的完成包不应被采用或删除")
    }

    @Test
    fun `磁盘文件摘要不符时删除且不恢复`() = runTest {
        val deletedPaths = mutableListOf<String>()
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.failure(IllegalStateException("不应重新下载")) },
            sha256OfFile = { "b".repeat(64) },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(UpdateFileEntry("/cache/app.apk", "app.apk", 1024L))
            },
        )

        downloader.syncTarget(asset.copy(sha256Digest = "sha256:" + "a".repeat(64)))
        advanceUntilIdle()

        assertEquals(UpdateDownloadState.Idle, downloader.state.value)
        assertEquals(listOf("/cache/app.apk"), deletedPaths)
    }

    // 规格变更（R-05，决策 D1 = fail-closed）：恢复路径同样不得把无法校验的旧完成包接回 Done。
    @Test
    fun `恢复时缺少摘要不接回完成态并删除候选文件`() = runTest {
        val deletedPaths = mutableListOf<String>()
        var digestCalculated = false
        val downloader = AppUpdateDownloader(
            scope = this,
            downloadFile = { _, _, _ -> Result.failure(IllegalStateException("不应重新下载")) },
            sha256OfFile = {
                digestCalculated = true
                digestHex
            },
            deleteFile = { path ->
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(UpdateFileEntry("/cache/app.apk", "app.apk", 1024L))
            },
        )

        downloader.syncTarget(untrustedAsset)
        advanceUntilIdle()

        assertEquals(UpdateDownloadState.Idle, downloader.state.value, "缺少摘要的完成包不得接回 Done")
        assertNull(downloader.installPathFor(untrustedAsset))
        assertEquals(listOf("/cache/app.apk"), deletedPaths, "无法校验的完成包应被删除")
        assertTrue(!digestCalculated, "无期望摘要时不应白算整包摘要")
    }


    @Test
    fun `已完成后立即下载同名新版本必须等旧包删除结束`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val deletionStarted = CountDownLatch(1)
        val allowDeletion = CountDownLatch(1)
        val secondDownloadStarted = CountDownLatch(1)
        val events = CopyOnWriteArrayList<String>()
        val downloadCalls = AtomicInteger(0)
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                val call = downloadCalls.incrementAndGet()
                events += "download-start-$call"
                if (call == 2) secondDownloadStarted.countDown()
                events += "download-end-$call"
                Result.success("/cache/app.apk")
            },
            sha256OfFile = { digestHex },
            deleteFile = {
                events += "delete-start"
                deletionStarted.countDown()
                allowDeletion.await(5, TimeUnit.SECONDS)
                events += "delete-end"
                true
            },
            scanUpdateDir = { emptyList() },
        )
        val replacement = asset.copy(
            downloadUrl = "https://example.com/app-new-release.apk",
            releaseTag = "v2.2.0",
        )
        try {
            downloader.start(asset)
            withTimeout(5_000) {
                while (downloader.state.value !is UpdateDownloadState.Done) yield()
            }
            downloader.start(replacement)
            assertTrue(deletionStarted.await(5, TimeUnit.SECONDS), "旧完成包应开始异步删除")
            val overlapped = secondDownloadStarted.await(500, TimeUnit.MILLISECONDS)
            allowDeletion.countDown()
            withTimeout(5_000) {
                while ((downloader.state.value as? UpdateDownloadState.Done)?.target != replacement.identity) yield()
            }
            assertFalse(overlapped, "新版本下载不得在旧包删除尚未结束时开始，否则可能被旧清理删掉新包")
            assertTrue(events.indexOf("delete-end") < events.indexOf("download-start-2"), "事件顺序必须为删除旧包完成后再下载新包: $events")
            assertEquals("/cache/app.apk", downloader.installPathFor(replacement))
        } finally {
            allowDeletion.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `安装失败丢弃后立即重新下载同一资产必须等旧包删除结束`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val deletionStarted = CountDownLatch(1)
        val allowDeletion = CountDownLatch(1)
        val secondDownloadStarted = CountDownLatch(1)
        val events = CopyOnWriteArrayList<String>()
        val downloadCalls = AtomicInteger(0)
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                val call = downloadCalls.incrementAndGet()
                events += "download-start-$call"
                if (call == 2) secondDownloadStarted.countDown()
                Result.success("/cache/app.apk")
            },
            sha256OfFile = { digestHex },
            deleteFile = {
                events += "delete-start"
                deletionStarted.countDown()
                allowDeletion.await(5, TimeUnit.SECONDS)
                events += "delete-end"
                true
            },
            scanUpdateDir = { emptyList() },
        )
        try {
            downloader.start(asset)
            withTimeout(5_000) {
                while (downloader.state.value !is UpdateDownloadState.Done) yield()
            }
            downloader.discardCompletedAfterInstallFailure(asset)
            assertEquals(UpdateDownloadState.Idle, downloader.state.value)
            downloader.start(asset)
            assertTrue(deletionStarted.await(5, TimeUnit.SECONDS), "丢弃旧完成包应开始异步删除")
            val overlapped = secondDownloadStarted.await(500, TimeUnit.MILLISECONDS)
            allowDeletion.countDown()
            withTimeout(5_000) {
                while ((downloader.state.value as? UpdateDownloadState.Done)?.target != asset.identity) yield()
            }
            assertFalse(overlapped, "重新下载不得与上一已完成包的清理并发写删同一文件")
            assertTrue(events.indexOf("delete-end") < events.indexOf("download-start-2"), "必须先删除旧包再开始重新下载: $events")
            assertEquals("/cache/app.apk", downloader.installPathFor(asset))
        } finally {
            allowDeletion.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `恢复校验失效旧包时立即开始下载不得并发删除新包`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val digestStarted = CountDownLatch(1)
        val allowDigest = CountDownLatch(1)
        val downloadStarted = CountDownLatch(1)
        val events = CopyOnWriteArrayList<String>()
        val digestCalls = AtomicInteger(0)
        val deletedPaths = CopyOnWriteArrayList<String>()
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                events += "download-start"
                downloadStarted.countDown()
                events += "download-end"
                Result.success("/cache/app.apk")
            },
            sha256OfFile = {
                if (digestCalls.incrementAndGet() == 1) {
                    events += "digest-start"
                    digestStarted.countDown()
                    allowDigest.await(5, TimeUnit.SECONDS)
                    "b".repeat(64)
                } else {
                    digestHex
                }
            },
            deleteFile = { path ->
                events += "delete-end"
                deletedPaths += path
                true
            },
            scanUpdateDir = {
                listOf(UpdateFileEntry("/cache/app.apk", "app.apk", 1024L))
            },
        )
        try {
            downloader.syncTarget(asset)
            assertTrue(digestStarted.await(5, TimeUnit.SECONDS), "磁盘恢复应开始校验旧候选包")
            downloader.start(asset)
            val downloadedEarly = downloadStarted.await(500, TimeUnit.MILLISECONDS)
            allowDigest.countDown()
            withTimeout(5_000) {
                while ((downloader.state.value as? UpdateDownloadState.Done)?.target != asset.identity) yield()
            }
            assertFalse(downloadedEarly, "旧包校验与删除尚未结束时不得并发下载并写入同一目标路径")
            assertTrue(events.indexOf("delete-end") < events.indexOf("download-start"), "必须先完成失效旧包的删除再下载新包: $events")
            assertEquals(listOf("/cache/app.apk"), deletedPaths)
            assertEquals("/cache/app.apk", downloader.installPathFor(asset))
        } finally {
            allowDigest.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `恢复期间取消后立即开始下载仍须等旧校验删除退出`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val digestStarted = CountDownLatch(1)
        val allowDigest = CountDownLatch(1)
        val downloadStarted = CountDownLatch(1)
        val events = CopyOnWriteArrayList<String>()
        val digestCalls = AtomicInteger(0)
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                events += "download-start"
                downloadStarted.countDown()
                Result.success("/cache/app.apk")
            },
            sha256OfFile = {
                if (digestCalls.incrementAndGet() == 1) {
                    digestStarted.countDown()
                    allowDigest.await(5, TimeUnit.SECONDS)
                    "b".repeat(64)
                } else {
                    digestHex
                }
            },
            deleteFile = { path ->
                events += "delete-end:$path"
                true
            },
            scanUpdateDir = { listOf(UpdateFileEntry("/cache/app.apk", "app.apk", 1024L)) },
        )
        try {
            downloader.syncTarget(asset)
            assertTrue(digestStarted.await(5, TimeUnit.SECONDS), "磁盘恢复应开始校验旧候选包")
            downloader.cancel()
            downloader.start(asset)
            val downloadedEarly = downloadStarted.await(500, TimeUnit.MILLISECONDS)
            allowDigest.countDown()
            withTimeout(5_000) {
                while ((downloader.state.value as? UpdateDownloadState.Done)?.target != asset.identity) yield()
            }
            assertFalse(downloadedEarly, "取消事件不得丢失仍在执行的旧校验删除任务，新下载必须等待它退出")
            assertTrue(events.indexOf("delete-end:/cache/app.apk") in 0 until events.indexOf("download-start"), "必须先完成旧包删除再下载: $events")
            assertEquals("/cache/app.apk", downloader.installPathFor(asset))
        } finally {
            allowDigest.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `切换目标时磁盘恢复扫描必须等旧完成包删除结束`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val deletionStarted = CountDownLatch(1)
        val allowDeletion = CountDownLatch(1)
        val events = CopyOnWriteArrayList<String>()
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ -> Result.success("/cache/app.apk") },
            sha256OfFile = { digestHex },
            deleteFile = {
                events += "delete-start"
                deletionStarted.countDown()
                allowDeletion.await(5, TimeUnit.SECONDS)
                events += "delete-end"
                true
            },
            scanUpdateDir = {
                events += "scan-start"
                events += "scan-end"
                emptyList()
            },
        )
        val replacement = asset.copy(
            downloadUrl = "https://example.com/app-new-release.apk",
            releaseTag = "v2.2.0",
        )
        try {
            downloader.start(asset)
            withTimeout(5_000) {
                while (downloader.state.value !is UpdateDownloadState.Done) yield()
            }
            downloader.syncTarget(replacement)
            assertEquals(UpdateDownloadState.Idle, downloader.state.value)
            assertTrue(deletionStarted.await(5, TimeUnit.SECONDS), "切换目标应开始异步删除旧完成包")
            val scannedEarly = withTimeoutOrNull(500) {
                while ("scan-start" !in events) yield()
                true
            } != null
            allowDeletion.countDown()
            withTimeout(5_000) {
                while ("scan-end" !in events) yield()
            }
            assertFalse(scannedEarly, "旧包删除尚未结束时不得开始磁盘恢复扫描: $events")
            assertTrue(events.indexOf("delete-end") < events.indexOf("scan-start"), "恢复扫描不得在旧包删除期间读取同一路径: $events")
            assertEquals(UpdateDownloadState.Idle, downloader.state.value)
        } finally {
            allowDeletion.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `取消后立即重新下载同一资产必须等旧任务的取消清理退出`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val firstStarted = CountDownLatch(1)
        val oldCleanupStarted = CountDownLatch(1)
        val secondCommitted = CountDownLatch(1)
        val oldCleanupDone = CountDownLatch(1)
        val files = CopyOnWriteArrayList<String>()
        val calls = AtomicInteger(0)
        val path = "/cache/app.apk"
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                if (calls.incrementAndGet() == 1) {
                    firstStarted.countDown()
                    try {
                        awaitCancellation()
                    } catch (cancelled: CancellationException) {
                        // 传输层收尾可能已经提交改名，取消清理稍后才删旧包；新包若抢先写入同路径就会被误删。
                        oldCleanupStarted.countDown()
                        secondCommitted.await(2, TimeUnit.SECONDS)
                        files.remove(path)
                        oldCleanupDone.countDown()
                        throw cancelled
                    }
                }
                files.add(path)
                secondCommitted.countDown()
                Result.success(path)
            },
            sha256OfFile = { digestHex },
            deleteFile = { files.remove(it) },
            scanUpdateDir = { emptyList() },
        )
        try {
            downloader.start(asset)
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS), "旧下载应已开始")
            downloader.cancel()
            assertTrue(oldCleanupStarted.await(5, TimeUnit.SECONDS), "应进入旧下载的取消清理")
            downloader.start(asset)
            assertTrue(oldCleanupDone.await(5, TimeUnit.SECONDS), "旧下载的取消清理应已退出")
            withTimeout(5_000) {
                while ((downloader.state.value as? UpdateDownloadState.Done)?.target != asset.identity) yield()
            }
            assertTrue(path in files, "重新下载完成的安装包不得被旧任务的取消收尾删除")
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `取消后立即恢复同一资产须等待旧下载取消清理完成`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val path = "/cache/app.apk"
        val files = CopyOnWriteArrayList<String>()
        val firstStarted = CountDownLatch(1)
        val cleanupStarted = CountDownLatch(1)
        val allowCleanup = CountDownLatch(1)
        val cleanupDone = CountDownLatch(1)
        val scanStarted = CountDownLatch(1)
        val scanFinished = CountDownLatch(1)
        val downloader = AppUpdateDownloader(
            scope = scope,
            downloadFile = { _, _, _ ->
                firstStarted.countDown()
                files.add(path)
                try {
                    awaitCancellation()
                } catch (cancelled: CancellationException) {
                    cleanupStarted.countDown()
                    allowCleanup.await(5, TimeUnit.SECONDS)
                    files.remove(path)
                    cleanupDone.countDown()
                    throw cancelled
                }
            },
            sha256OfFile = { digestHex },
            deleteFile = { path -> files.remove(path) },
            scanUpdateDir = {
                scanStarted.countDown()
                val entries = if (path in files) listOf(UpdateFileEntry(path, "app.apk", 1024L)) else emptyList()
                scanFinished.countDown()
                entries
            },
        )
        try {
            downloader.start(asset)
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS), "旧下载应已开始")
            downloader.cancel()
            assertTrue(cleanupStarted.await(5, TimeUnit.SECONDS), "应进入旧下载的取消清理")
            downloader.syncTarget(asset)
            val scannedBeforeCleanup = scanStarted.await(750, TimeUnit.MILLISECONDS)
            allowCleanup.countDown()
            assertTrue(cleanupDone.await(5, TimeUnit.SECONDS), "旧下载的取消清理应已退出")
            assertTrue(scanStarted.await(5, TimeUnit.SECONDS), "清理完成后应执行磁盘恢复扫描")
            assertTrue(scanFinished.await(5, TimeUnit.SECONDS), "恢复扫描应已完成")
            assertFalse(scannedBeforeCleanup, "旧下载尚未完成取消清理时不得扫描并恢复安装包")
            assertEquals(UpdateDownloadState.Idle, downloader.state.value, "被取消任务清理掉的旧包不得被恢复为 Done")
            assertTrue(files.isEmpty(), "恢复不得保留已被旧任务取消收尾删除的安装包")
        } finally {
            allowCleanup.countDown()
            scope.cancel()
        }
    }
}
