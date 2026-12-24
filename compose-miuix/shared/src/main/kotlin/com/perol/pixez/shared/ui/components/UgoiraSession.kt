package com.perol.pixez.shared.ui.components

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.UgoiraFrame
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.IllustRepository
import com.perol.pixez.shared.platform.UgoiraZipExtractor
import com.perol.pixez.shared.platform.getAppCacheDirectory
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import java.nio.file.Files
import kotlin.math.roundToInt

/**
 * Ugoira 动图双缓冲滑动窗口帧解码器。
 *
 * 避免一次性将 100+ 帧全部解码为 ImageBitmap 驻留堆引发 OOM；
 * 仅在内存中维护当前播放窗口附近的 ImageBitmap，并在后台预解码下一帧。
 *
 * 帧文件读写与位图缓存都可能被并发的播放循环访问，因此内部状态以 [synchronized]
 * 保护；解码本身在锁外完成，避免长耗时的解码阻塞其他访问者。
 */
internal class UgoiraFrameProvider(
    val frames: List<UgoiraFrame>,
    private val framesDir: Path,
) {
    private val cache = mutableMapOf<Int, ImageBitmap>()
    private val inFlightPreload = mutableSetOf<Int>()
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 仅读取已解码缓存，不做任何磁盘读/解码操作，可在组合期安全调用。 */
    fun getCachedFrame(index: Int): ImageBitmap? = synchronized(cache) { cache[index] }

    /** 同步取帧：缓存未命中时在调用方调度器上解码，调用方须位于 Default 等后台调度器。 */
    fun getFrameBitmap(index: Int): ImageBitmap? {
        getCachedFrame(index)?.let { return it }
        return decodeAndCache(index)
    }

    /**
     * 提交式预解码（E-2）：在 Default 调度器后台解码下一帧，调用方立即返回不等解码；
     * 已缓存或在途的帧会被忽略，缓存仍维持 MAX_DECODED_FRAMES 滑动窗口。
     */
    fun requestPreload(index: Int) {
        if (frames.isEmpty()) return
        val nextIdx = (index + 1) % frames.size
        val shouldStart = synchronized(cache) {
            // cache 的读必须在 cache 锁内（LinkedHashMap 非线程安全）；判重写回 inFlightPreload 锁
            if (cache.containsKey(nextIdx)) {
                false
            } else {
                synchronized(inFlightPreload) { inFlightPreload.add(nextIdx) }
            }
        }
        if (!shouldStart) return
        preloadScope.launch {
            try {
                decodeAndCache(nextIdx)
            } finally {
                synchronized(inFlightPreload) { inFlightPreload.remove(nextIdx) }
            }
        }
    }

    /** 会话被缓存淘汰后取消在途预解码任务并释放调度资源。 */
    fun release() {
        preloadScope.cancel()
    }

    private fun decodeAndCache(index: Int): ImageBitmap? {
        val frame = frames.getOrNull(index) ?: return null
        val bitmap = decodeFrame(frame) ?: return null
        synchronized(cache) {
            cache[index] = bitmap
            // 维持最多 8 帧已解码位图窗口，及时回收远离当前播放点的位图
            trimWindow(index)
        }
        return bitmap
    }

    private fun trimWindow(index: Int) {
        if (cache.size > MAX_DECODED_FRAMES) {
            val keysToRemove = cache.keys.filter { key ->
                val diff = kotlin.math.abs(key - index)
                val cyclicDiff = frames.size - diff
                minOf(diff, cyclicDiff) > DECODED_WINDOW_RADIUS
            }
            keysToRemove.forEach { cache.remove(it) }
        }
    }

    /** 从磁盘读取并解码一帧；路径越界、文件缺失或解码失败时返回 null。 */
    private fun decodeFrame(frame: UgoiraFrame): ImageBitmap? {
        val framePath = resolveSafeUgoiraFramePath(framesDir, frame.file) ?: return null
        val bytes = runCatching {
            if (FileSystem.SYSTEM.exists(framePath)) {
                FileSystem.SYSTEM.read(framePath) { readByteArray() }
            } else {
                null
            }
        }.getOrNull() ?: return null
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    private companion object {
        const val MAX_DECODED_FRAMES = 8
        const val DECODED_WINDOW_RADIUS = 3
    }
}

/**
 * 一次已就绪的 Ugoira 播放会话：解码器 + 其帧来源的临时文件。
 *
 * 该对象由 [UgoiraSessionCache] 按作品 ID 复用，因此**必须跨视图共享**：
 * 详情页内嵌播放器与全屏查看器会同时持有同一实例；保存流程读取共享 ZIP 时也持有引用。
 *
 * 播放进度不存放在这里——活跃帧索引由各播放视图各自持有（见 [UgoiraPlayback]），
 * 跨视图续播所需的起始帧通过 [beginPlayback] 快照传递，避免两个并发循环互相改写同一状态。
 */
internal class UgoiraReadySession(
    val provider: UgoiraFrameProvider,
    val tempZipPath: Path?,
    val framesDir: Path?,
    val zipUrl: String,
) {
    /** 最近一次播放进度，仅在视图进入/离开时读写，作为跨视图续播的交接点。 */
    private var lastFrameIndex: Int = 0
    private var activePlaybacks: Int = 0
    private var retired: Boolean = false
    private var resourcesReleased: Boolean = false

    /**
     * 领取一次播放并取得起始帧索引（上一次会话离开时的进度，首次为 0）。
     *
     * 内嵌播放器与全屏查看器各自调用一次并与 [endPlayback] 配对，互不干扰。
     * 领取次数决定已淘汰会话的资源何时回收，不改写进度快照。
     */
    @Synchronized
    fun beginPlayback(): Int {
        activePlaybacks++
        return lastFrameIndex.coerceAtLeast(0)
    }

    /** 登记播放之外的共享临时资源使用（例如保存读取），不改写续播进度，使用结束须调用 [endPlayback]。 */
    @Synchronized
    internal fun retainExternalReference() {
        activePlaybacks++
    }

    /** 释放当前持有者引用；冗余调用不改变计数，仅最后一个引用释放时回收已淘汰资源。 */
    fun endPlayback() {
        val cleanup = synchronized(this) {
            if (activePlaybacks > 0) activePlaybacks--
            canReleaseResourcesLocked()
        }
        if (cleanup) releaseResources()
    }

    /** 缓存不再保留本会话；仍有播放视图或共享保存读取持有时延迟至最后一次 [endPlayback] 再释放。 */
    internal fun retireFromCache() {
        val cleanup = synchronized(this) {
            retired = true
            canReleaseResourcesLocked()
        }
        if (cleanup) releaseResources()
    }

    private fun canReleaseResourcesLocked(): Boolean {
        if (!retired || activePlaybacks > 0 || resourcesReleased) return false
        resourcesReleased = true
        return true
    }

    private fun releaseResources() {
        provider.release()
        tempZipPath?.let { runCatching { FileSystem.SYSTEM.delete(it) } }
        framesDir?.let { runCatching { FileSystem.SYSTEM.deleteRecursively(it) } }
    }

    /** 播报本次播放进度，供后续视图续播。 */
    @Synchronized
    fun reportProgress(index: Int) {
        lastFrameIndex = index
    }
}

/**
 * 进程内轻量级最近动图会话缓存（最多保留 [MAX_ENTRIES] 个作品），
 * 确保从详情页内嵌视图切换到全屏查看器时零延迟无缝续播，不重复请求网络。
 *
 * 缓存被多个组合作用域的协程并发访问，故以 [synchronized] 保护。淘汰或清出仅取消查找缓存；
 * 无活跃引用的会话立即清理临时 zip 与帧目录，仍被内嵌/全屏视图或保存读取持有的会话由最后一次释放回收。
 */
internal object UgoiraSessionCache {
    private const val MAX_ENTRIES = 2
    private val map = LinkedHashMap<Long, UgoiraReadySession>()

    /** 按作品 ID 分区串行在途加载：同作品只允许一个下载/解包流程，不同分区仍可并行。 */
    private val loadLocks = Array(LOAD_LOCK_STRIPES) { Mutex() }

    @Synchronized
    fun get(illustId: Long): UgoiraReadySession? = map[illustId]

    /**
     * 在同一缓存锁内取得当前会话并领取引用，避免保存读取共享 ZIP 时被并发淘汰清理；
     * 无论操作正常返回、抛异常或被取消，都在 finally 释放引用，未命中返回 null。
     */
    suspend fun <T> withRetainedSession(illustId: Long, block: suspend (UgoiraReadySession) -> T): T? {
        val session = synchronized(this) {
            map[illustId]?.also { it.retainExternalReference() }
        } ?: return null
        return try {
            block(session)
        } finally {
            session.endPlayback()
        }
    }

    /** 串行化同一作品分区的加载并在锁内二次检查缓存，避免复用共享临时路径或派生多个会话。 */
    suspend fun <T> withLoadLock(illustId: Long, block: suspend () -> T): T {
        val stripe = if (illustId < 0L) (illustId and Long.MAX_VALUE) else illustId
        return loadLocks[(stripe % LOAD_LOCK_STRIPES).toInt()].withLock { block() }
    }

    @Synchronized
    fun put(illustId: Long, session: UgoiraReadySession) {
        val replaced = map.put(illustId, session)
        if (replaced != null && replaced !== session) replaced.retireFromCache()
        while (map.size > MAX_ENTRIES) {
            val eldestKey = map.entries.firstOrNull()?.key ?: break
            map.remove(eldestKey)?.retireFromCache()
        }
    }

    /** 清空查找缓存；每个会话按活跃引用决定立即或延后回收临时文件。 */
    @Synchronized
    fun clear() {
        val sessions = map.values.toList()
        map.clear()
        sessions.forEach { it.retireFromCache() }
    }

    private const val LOAD_LOCK_STRIPES = 32
}

/**
 * 加载（或复用）某个作品的 Ugoira 播放会话。
 *
 * 内嵌播放器与全屏查看器共用这一条流水线：命中缓存直接返回，
 * 否则依次拉取元数据、下载 zip、落盘、解包写帧、预热首帧，最后入缓存。
 * 同作品的并发未命中会等待首个在途加载并在完成后复用同一会话，避免共用临时路径的重复下载与解包；
 * 等待者可独立取消，首个加载失败或取消会释放锁并清理临时文件，后续等待者取得锁后重新尝试。
 *
 * @param illustId 作品 ID。
 * @param illustRepository 用于获取元数据与 zip。
 * @param onStage 阶段回调，供调用方更新加载文案。
 * @return 就绪会话；元数据无有效帧时返回 null。
 */
internal suspend fun loadUgoiraSession(
    illustId: Long,
    illustRepository: IllustRepository,
    onStage: (ugoiraStage: UgoiraLoadStage) -> Unit,
    onProgress: ((UgoiraLoadProgress) -> Unit)? = null,
): UgoiraReadySession? {
    UgoiraSessionCache.get(illustId)?.let { return it }
    // 等待同作品的既存加载时仍可被取消，不持有临时文件；首个调用结束（成功或失败）后重新检查缓存。
    return UgoiraSessionCache.withLoadLock(illustId) {
        UgoiraSessionCache.get(illustId) ?: loadUgoiraSessionLocked(
            illustId = illustId,
            illustRepository = illustRepository,
            onStage = onStage,
            onProgress = onProgress,
        )
    }
}

private suspend fun loadUgoiraSessionLocked(
    illustId: Long,
    illustRepository: IllustRepository,
    onStage: (ugoiraStage: UgoiraLoadStage) -> Unit,
    onProgress: ((UgoiraLoadProgress) -> Unit)? = null,
): UgoiraReadySession? {
    onStage(UgoiraLoadStage.LoadingMetadata)
    onProgress?.invoke(UgoiraLoadProgress(UgoiraLoadStage.LoadingMetadata, stageProgress = null, overallProgress = null))
    val metadataResponse = illustRepository.getUgoiraMetadata(illustId)
    val zipUrl = metadataResponse.ugoiraMetadata.zipUrls.medium
    val totalFrames = metadataResponse.ugoiraMetadata.frames.size

    onStage(UgoiraLoadStage.Downloading)
    onProgress?.invoke(UgoiraLoadProgress(UgoiraLoadStage.Downloading, stageProgress = null, overallProgress = null))
    // 中-15：流式下载，zip 边拉取边落盘，不再整体读入堆内存；
    // 下载/写盘失败时 downloadUgoiraZipToFile 已清理半成品并抛出。
    val tempZipPath = getAppCacheDirectory() / "ugoira_temp_${illustId}.zip"
    illustRepository.downloadUgoiraZipToFile(zipUrl, tempZipPath) { bytesRead, totalBytes ->
        val stageProgress = resolveUgoiraDownloadProgress(bytesRead, totalBytes)
        onProgress?.invoke(
            UgoiraLoadProgress(
                stage = UgoiraLoadStage.Downloading,
                stageProgress = stageProgress,
                overallProgress = resolveUgoiraOverallProgress(UgoiraLoadStage.Downloading, stageProgress),
            ),
        )
    }

    onStage(UgoiraLoadStage.Extracting)
    val initialExtractProgress = resolveUgoiraExtractProgress(0, totalFrames)
    onProgress?.invoke(
        UgoiraLoadProgress(
            stage = UgoiraLoadStage.Extracting,
            stageProgress = initialExtractProgress,
            overallProgress = resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, initialExtractProgress),
        ),
    )
    val framesDir = getAppCacheDirectory() / "ugoira_frames_${illustId}"
    try {
        // 流式解压：解压器直接从临时 zip 逐 entry 写帧文件，不再整体驻留内存
        val extractedNameSet = withContext(Dispatchers.IO) {
            UgoiraZipExtractor().extractFrames(tempZipPath, framesDir) { extractedCount ->
                val stageProgress = resolveUgoiraExtractProgress(extractedCount, totalFrames)
                onProgress?.invoke(
                    UgoiraLoadProgress(
                        stage = UgoiraLoadStage.Extracting,
                        stageProgress = stageProgress,
                        overallProgress = resolveUgoiraOverallProgress(UgoiraLoadStage.Extracting, stageProgress),
                    ),
                )
            }
        }.map { it.name }.toSet()
        val validFrames = metadataResponse.ugoiraMetadata.frames.filter { it.file in extractedNameSet }

        if (validFrames.isEmpty()) {
            // 无有效帧：清理临时 zip 与空帧目录后返回，避免残留累积。
            cleanupUgoiraLoadFailure(illustId, tempZipPath, framesDir)
            return null
        }

        val provider = UgoiraFrameProvider(validFrames, framesDir)
        withContext(Dispatchers.Default) {
            provider.getFrameBitmap(0)
            provider.requestPreload(0)
        }
        val session = UgoiraReadySession(
            provider = provider,
            tempZipPath = tempZipPath,
            framesDir = framesDir,
            zipUrl = zipUrl,
        )
        UgoiraSessionCache.put(illustId, session)
        return session
    } catch (e: Throwable) {
        // 失败路径同样清理临时文件：反复失败时缓存目录可能累积数百 MB 残留。
        cleanupUgoiraLoadFailure(illustId, tempZipPath, framesDir)
        throw e
    }
}

/**
 * 删除一次失败的 ugoira 加载留下的临时 zip 与帧目录；路径可能不存在，尽力清理即可。
 * 同作品的并发加载可能已成功入缓存并开始播放，此时帧目录仍在被读取，须保留。
 */
private fun cleanupUgoiraLoadFailure(illustId: Long, tempZipPath: Path?, framesDir: Path) {
    tempZipPath?.let { runCatching { FileSystem.SYSTEM.delete(it) } }
    if (UgoiraSessionCache.get(illustId) == null) {
        runCatching { FileSystem.SYSTEM.deleteRecursively(framesDir) }
    }
}

/** [loadUgoiraSession] 的加载阶段，用于向用户呈现进度文案。 */
internal enum class UgoiraLoadStage {
    LoadingMetadata,
    Downloading,
    Extracting,
}

/**
 * Ugoira 加载阶段与归一化进度快照。
 *
 * @property stage 当前加载阶段。
 * @property stageProgress 当前阶段归一化进度（0f..1f），未知总长或元数据阶段为 null。
 * @property overallProgress 跨阶段单调总进度（0f..1f），未知总长时为 null。
 */
internal data class UgoiraLoadProgress(
    val stage: UgoiraLoadStage,
    val stageProgress: Float? = null,
    val overallProgress: Float? = null,
)

internal fun resolveUgoiraDownloadProgress(bytesRead: Long, totalBytes: Long?): Float? {
    if (totalBytes == null || totalBytes <= 0L || bytesRead < 0L) return null
    return (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

internal fun resolveUgoiraExtractProgress(extractedCount: Int, totalFrames: Int): Float? {
    if (totalFrames <= 0 || extractedCount < 0) return null
    return (extractedCount.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
}

private const val UGOIRA_DOWNLOAD_PROGRESS_WEIGHT = 0.75f

internal fun resolveUgoiraOverallProgress(stage: UgoiraLoadStage, stageProgress: Float?): Float? {
    if (stageProgress == null || !stageProgress.isFinite()) return null
    val clamped = stageProgress.coerceIn(0f, 1f)
    return when (stage) {
        UgoiraLoadStage.LoadingMetadata -> null
        UgoiraLoadStage.Downloading -> (clamped * UGOIRA_DOWNLOAD_PROGRESS_WEIGHT).coerceIn(0f, UGOIRA_DOWNLOAD_PROGRESS_WEIGHT)
        UgoiraLoadStage.Extracting ->
            (UGOIRA_DOWNLOAD_PROGRESS_WEIGHT + clamped * (1f - UGOIRA_DOWNLOAD_PROGRESS_WEIGHT))
                .coerceIn(UGOIRA_DOWNLOAD_PROGRESS_WEIGHT, 1f)
    }
}

internal fun formatUgoiraLoadingLabel(stageText: String, progress: Float?): String {
    if (progress == null || !progress.isFinite()) return stageText
    val percent = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
    return "$stageText $percent%"
}

/**
 * 驱动 Ugoira 逐帧循环，直到调用方协程被取消。
 *
 * 帧索引由本函数独占维护并作为参数回传给调用方渲染，多个视图各自启动一条循环时
 * 互不干扰；进度同时回写到 [session]，供下一个视图续播。
 *
 * @param session 已就绪的播放会话。
 * @param startFrameIndex 起始帧索引。
 * @param onFrame 每帧回调，参数为应当渲染的帧索引；本视图据此渲染。
 * @param onProgress 进度回调，用于把播放位置回写给会话以支持跨视图续播。
 */
internal suspend fun runUgoiraFrameLoop(
    session: UgoiraReadySession,
    startFrameIndex: Int,
    onFrame: (frameIndex: Int) -> Unit,
    onProgress: (frameIndex: Int) -> Unit,
) {
    val frames = session.provider.frames
    if (frames.isEmpty()) return

    var frameIndex = startFrameIndex.coerceIn(0, frames.lastIndex)
    var nextFrameTargetTime = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
    try {
        while (currentCoroutineContext().isActive) {
            onFrame(frameIndex)
            val expectedDelay = frames.getOrNull(frameIndex)?.delay?.toLong()?.coerceAtLeast(MIN_FRAME_DELAY_MILLIS)
                ?: MIN_FRAME_DELAY_MILLIS
            nextFrameTargetTime += expectedDelay

            session.provider.requestPreload(frameIndex)
            frameIndex = (frameIndex + 1) % frames.size
            onProgress(frameIndex)

            val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
            val waitTime = nextFrameTargetTime - now
            if (waitTime > 0L) {
                delay(waitTime)
            } else if (now - nextFrameTargetTime > expectedDelay * 2) {
                nextFrameTargetTime = now
            }
        }
    } finally {
        session.reportProgress(frameIndex)
    }
    // 循环仅在协程取消时退出，此处不额外处理。
}

/** 单帧最短展示时长，避免异常元数据导致空转。 */
private const val MIN_FRAME_DELAY_MILLIS = 10L

/**
 * 保存一个 Ugoira 作品：拉取元数据与原始 zip 后交给 [DownloadRepository] 落盘并记录下载历史。
 *
 * 详情页顶栏与全屏查看器共用这一条保存路径，避免两处各自维护一份
 * 「取元数据 → 下 zip → 保存」的流程而出现口径漂移。
 *
 * @param illust 目标作品。
 * @param illustRepository 元数据与 zip 数据源。
 * @param downloadRepository 落盘与历史记录。
 * @return 保存结果，失败时携带异常。
 */
internal suspend fun saveUgoiraIllust(
    illust: Illust,
    illustRepository: IllustRepository,
    downloadRepository: DownloadRepository,
): Result<String> = suspendRunCatchingNonCancel {
    // 中-15：优先复用播放会话已缓存的 zip 文件，全程流式复制/落盘，zip 不整体读入堆内存。
    // saveUgoiraZipFromFile 消费后会删除来源文件，故先复制到独立临时文件，
    // 保留会话缓存 zip 供播放与后续保存复用。
    // 读取共享来源前先领取会话租约；复制/保存期间即使缓存淘汰该作品也不能删除来源文件。
    val savedFromCachedZip = UgoiraSessionCache.withRetainedSession(illust.id) { cachedSession ->
        val cachedZipPath = cachedSession.tempZipPath
        if (cachedZipPath != null && cachedSession.zipUrl.isNotBlank() &&
            withContext(Dispatchers.IO) {
                runCatching { FileSystem.SYSTEM.exists(cachedZipPath) }.getOrDefault(false)
            }
        ) {
            val copyPath = withContext(Dispatchers.IO) { newUgoiraSaveTempPath(illust.id) }
            try {
                withContext(Dispatchers.IO) {
                    FileSystem.SYSTEM.source(cachedZipPath).use { fileSource ->
                        FileSystem.SYSTEM.write(copyPath) {
                            writeAll(fileSource.buffer())
                        }
                    }
                }
                downloadRepository.saveUgoiraZipFromFile(
                    illust = illust,
                    zipPath = copyPath,
                    zipUrl = cachedSession.zipUrl,
                )
            } finally {
                cleanupUgoiraSaveTemp(copyPath)
            }
        } else {
            null
        }
    }
    if (savedFromCachedZip != null) return@suspendRunCatchingNonCancel savedFromCachedZip

    val meta = illustRepository.getUgoiraMetadata(illust.id)
    val zipUrl = meta.ugoiraMetadata.zipUrls.medium
    val saveTempPath = withContext(Dispatchers.IO) { newUgoiraSaveTempPath(illust.id) }
    try {
        // 中-15：流式下载，zip 边拉取边落盘，不再整体读入堆内存。
        illustRepository.downloadUgoiraZipToFile(zipUrl, saveTempPath)
        downloadRepository.saveUgoiraZipFromFile(illust = illust, zipPath = saveTempPath, zipUrl = zipUrl)
    } finally {
        cleanupUgoiraSaveTemp(saveTempPath)
    }
}

/** 为一次 ugoira 保存分配独立的临时 zip 路径，避免同作品并发保存互相覆盖。 */
internal fun newUgoiraSaveTempPath(
    illustId: Long,
    timestampMillis: Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
): Path =
    Files.createTempFile(
        java.nio.file.Paths.get(getAppCacheDirectory().toString()),
        "ugoira_save_${illustId}_${timestampMillis}_",
        ".zip",
    ).toString().toPath()

/** 兜底清理保存用临时 zip：保存成功时来源已被平台实现消费删除，此处仅清理失败路径残留。 */
private suspend fun cleanupUgoiraSaveTemp(tempPath: Path) {
    withContext(NonCancellable + Dispatchers.IO) {
        runCatching { if (FileSystem.SYSTEM.exists(tempPath)) FileSystem.SYSTEM.delete(tempPath) }
    }
}

/**
 * 校验 Ugoira 帧文件名不发生路径穿越：仅允许落在 [framesDir] 根目录下的安全单级文件名。
 */
internal fun resolveSafeUgoiraFramePath(framesDir: Path, rawFileName: String): Path? {
    val trimmed = rawFileName.trim()
    if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
    if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains(':')) return null
    val baseNormalized = framesDir.normalized()
    val resolved = (baseNormalized / trimmed).normalized()
    if (resolved.parent != baseNormalized) return null
    return resolved
}
