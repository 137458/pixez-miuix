package com.perol.pixez.shared.ui.components

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 缓存淘汰与活跃播放视图的资源生命周期验证：
 * 缓存只决定后续查找能否命中，不能删除仍由内嵌/全屏视图或保存读取持有的帧与 zip。
 */
class UgoiraSessionLifecycleTest {

    private fun newRoot(): Path =
        FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pixez_ugoira_lifecycle_${Random.nextLong()}"

    private fun sessionIn(root: Path, tag: String, frames: Int): UgoiraReadySession {
        val framesDir = root / "frames_$tag"
        val zip = root / "archive_$tag.zip"
        FileSystem.SYSTEM.createDirectory(framesDir, mustCreate = true)
        FileSystem.SYSTEM.write(zip) { writeUtf8("PK_$tag") }
        repeat(frames) { index ->
            FileSystem.SYSTEM.write(framesDir / "%06d.jpg".format(index)) { writeUtf8("frame-$tag-$index") }
        }
        return UgoiraReadySession(
            provider = UgoiraFrameProvider(frames = emptyList(), framesDir = framesDir),
            tempZipPath = zip,
            framesDir = framesDir,
            zipUrl = "https://i.pximg.net/img-zip-ugoira/v1/$tag.zip",
        )
    }

    private fun assertResources(session: UgoiraReadySession, expected: Boolean, message: String) {
        val zip = session.tempZipPath
        val dir = session.framesDir
        assertTrue(zip != null && dir != null, "测试会话必须拥有真实临时资源")
        val zipExists = FileSystem.SYSTEM.exists(zip)
        val frameExists = FileSystem.SYSTEM.exists(dir / "000000.jpg")
        assertEquals(expected, zipExists, "$message（zip exists=$zipExists）")
        assertEquals(expected, frameExists, "$message（frame exists=$frameExists）")
    }

    @Test
    fun `活跃会话被缓存淘汰时保留文件，最后一个视图离开后再回收`() {
        UgoiraSessionCache.clear()
        val root = newRoot()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val active = sessionIn(root, "evicted-active", 2)
            val second = sessionIn(root, "second", 1)
            val third = sessionIn(root, "third", 1)
            UgoiraSessionCache.put(11L, active)
            assertEquals(0, active.beginPlayback())
            assertResources(active, expected = true, message = "刚登记的活跃会话资源应存在")
            UgoiraSessionCache.put(12L, second)
            UgoiraSessionCache.put(13L, third)
            assertNull(UgoiraSessionCache.get(11L), "容量为 2 时最旧会话应离开查找缓存")
            assertResources(active, expected = true, message = "仍有活跃播放视图时淘汰会话不得提前删除其临时资源")
            active.reportProgress(1)
            active.endPlayback()
            assertResources(active, expected = false, message = "最后一个活跃视图结束且会话已淘汰时应回收 zip 与帧目录")
            assertResources(second, expected = true, message = "仍留在缓存内的其他作品资源不受影响")
            assertResources(third, expected = true, message = "最新登记作品资源不受影响")
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }

    @Test
    fun `两个视图共享会话时淘汰后仅等最后一个视图结束才清理`() {
        UgoiraSessionCache.clear()
        val root = newRoot()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val active = sessionIn(root, "shared-active", 3)
            val second = sessionIn(root, "other-second", 1)
            val third = sessionIn(root, "other-third", 1)
            UgoiraSessionCache.put(21L, active)
            active.reportProgress(2)
            assertEquals(2, active.beginPlayback(), "内嵌视图应从最近进度领取")
            UgoiraSessionCache.put(22L, second)
            UgoiraSessionCache.put(23L, third)
            assertNull(UgoiraSessionCache.get(21L))
            assertEquals(2, active.beginPlayback(), "全屏视图应继续领取同一会话的进度")
            assertResources(active, expected = true, message = "两个活跃视图持有期间淘汰不得清理资源")
            active.reportProgress(5)
            active.endPlayback()
            assertResources(active, expected = true, message = "还有一个视图持有会话时不得清理资源")
            active.endPlayback()
            assertResources(active, expected = false, message = "最后一个视图结束后才清理淘汰会话资源")
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }

    @Test
    fun `显式清空查找缓存仍延后回收活跃会话资源`() {
        UgoiraSessionCache.clear()
        val root = newRoot()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val active = sessionIn(root, "clear-active", 2)
            UgoiraSessionCache.put(31L, active)
            active.beginPlayback()
            UgoiraSessionCache.clear()
            assertNull(UgoiraSessionCache.get(31L))
            assertResources(active, expected = true, message = "清空查找缓存时活跃视图仍持有帧与 zip")
            active.endPlayback()
            assertResources(active, expected = false, message = "清空后的最后一个视图离开应回收资源")
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }

    @Test
    fun `同一作品重新登记保留旧活跃会话资源至旧视图释放`() {
        UgoiraSessionCache.clear()
        val root = newRoot()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val previous = sessionIn(root, "replaced-previous", 2)
            val replacement = sessionIn(root, "replaced-new", 3)
            UgoiraSessionCache.put(41L, previous)
            previous.beginPlayback()
            UgoiraSessionCache.put(41L, replacement)
            assertTrue(UgoiraSessionCache.get(41L) === replacement, "新登记会话应替换旧查找项")
            assertResources(previous, expected = true, message = "被替换但仍有视图持有的旧会话不能提前清理")
            assertResources(replacement, expected = true, message = "新会话资源应保留")
            previous.endPlayback()
            assertResources(previous, expected = false, message = "旧会话最后持有者释放后应回收")
            assertResources(replacement, expected = true, message = "回收旧会话不得影响同作品新会话")
        } finally {
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }

    @Test
    fun `保存读取共享缓存来源期间淘汰不得删除仍在使用的压缩包`() = runBlocking {
        UgoiraSessionCache.clear()
        val root = newRoot()
        val entered = CompletableDeferred<Unit>()
        val finishRead = CompletableDeferred<Unit>()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val source = sessionIn(root, "save-source", 2)
            val second = sessionIn(root, "save-second", 1)
            val third = sessionIn(root, "save-third", 1)
            UgoiraSessionCache.put(51L, source)
            val reader = async {
                UgoiraSessionCache.withRetainedSession(51L) { held ->
                    entered.complete(Unit)
                    finishRead.await()
                    assertResources(held, expected = true, message = "保存读取期间即使缓存移除该作品也必须保留来源 ZIP 与帧")
                }
            }
            withTimeout(5_000) { entered.await() }
            UgoiraSessionCache.put(52L, second)
            UgoiraSessionCache.put(53L, third)
            assertNull(UgoiraSessionCache.get(51L), "淘汰后新查找不应命中旧会话")
            assertResources(source, expected = true, message = "保存操作尚未结束，淘汰查找项不得删除其来源 ZIP")
            finishRead.complete(Unit)
            withTimeout(5_000) { reader.await() }
            assertResources(source, expected = false, message = "保存操作结束后已淘汰会话可以回收资源")
        } finally {
            finishRead.complete(Unit)
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }

    @Test
    fun `共享保存读取取消或失败都会释放引用并回收已淘汰资源`() = runBlocking {
        UgoiraSessionCache.clear()
        val root = newRoot()
        val entered = CompletableDeferred<Unit>()
        try {
            FileSystem.SYSTEM.createDirectory(root, mustCreate = true)
            val cancelledSource = sessionIn(root, "cancelled-reader", 2)
            UgoiraSessionCache.put(61L, cancelledSource)
            val reading = async {
                UgoiraSessionCache.withRetainedSession(61L) { _ ->
                    entered.complete(Unit)
                    awaitCancellation()
                }
            }
            withTimeout(5_000) { entered.await() }
            UgoiraSessionCache.put(62L, sessionIn(root, "cancel-filler-2", 1))
            UgoiraSessionCache.put(63L, sessionIn(root, "cancel-filler-3", 1))
            assertResources(cancelledSource, expected = true, message = "取消前仍持有的来源应保留")
            reading.cancelAndJoin()
            assertResources(cancelledSource, expected = false, message = "读取协程取消后应释放引用并回收已淘汰来源")

            val failedSource = sessionIn(root, "failed-reader", 2)
            val replacement = sessionIn(root, "failure-replacement", 1)
            UgoiraSessionCache.put(64L, failedSource)
            val failed = runCatching {
                UgoiraSessionCache.withRetainedSession(64L) { _ -> error("simulated save copy failure") }
            }
            assertTrue(failed.isFailure, "保存读取异常应继续向调用方传播")
            UgoiraSessionCache.put(64L, replacement)
            assertResources(failedSource, expected = false, message = "读取抛异常释放最后一个引用后，被替换的旧来源应可回收")
            assertResources(replacement, expected = true, message = "异常释放不得影响替换后的新会话")
        } finally {
            entered.cancel()
            UgoiraSessionCache.clear()
            runCatching { FileSystem.SYSTEM.deleteRecursively(root) }
        }
    }
}
