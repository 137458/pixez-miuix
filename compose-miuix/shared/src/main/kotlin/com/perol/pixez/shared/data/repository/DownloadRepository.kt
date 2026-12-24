package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTask
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.AppErrorKind
import com.perol.pixez.shared.network.PixivApiException
import com.perol.pixez.shared.network.PixivHosts
import com.perol.pixez.shared.network.StreamingDownload
import com.perol.pixez.shared.platform.DownloadNotificationSink
import com.perol.pixez.shared.platform.DownloadNotifier
import com.perol.pixez.shared.platform.FileNameEvalPolicy
import com.perol.pixez.shared.platform.FileNamePolicy
import com.perol.pixez.shared.platform.IllustEvalPayload
import com.perol.pixez.shared.platform.IllustFileSaver
import com.perol.pixez.shared.platform.JsNameEvaluator
import com.perol.pixez.shared.platform.WebViewJsNameEvaluator
import com.perol.pixez.shared.platform.IllustSaver
import com.perol.pixez.shared.platform.AndroidSafDocumentTree
import com.perol.pixez.shared.platform.AndroidSafTreePicker
import com.perol.pixez.shared.platform.SafIllustSaver
import com.perol.pixez.shared.platform.SafTreePicker
import com.perol.pixez.shared.platform.SafTreeUriStore
import com.perol.pixez.shared.platform.SaveMode
import com.perol.pixez.shared.platform.SaveModeSaver
import com.perol.pixez.shared.platform.SettingsSafTreeUriStore
import com.perol.pixez.shared.platform.mapToPictureSource
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import com.perol.pixez.shared.platform.getAppCacheDirectory
import io.ktor.client.request.prepareGet
import io.ktor.http.Url
import java.util.concurrent.ConcurrentHashMap

/** 用户未自定义命名模板时的默认文件名格式。 */
private const val DEFAULT_NAME_FORMAT = "{illust_id}_p{part}"

/** 同一历史记录的重试已在进行；批量重试据此跳过重复占用，不把它计为一次真实失败。 */
class DownloadRetryInProgressException(val historyId: Long) :
    IllegalStateException("该下载历史记录正在重试中: id=$historyId")

/**
 * 插画下载仓库：负责解析原图 URL、下载图片字节并调用平台保存，
 * 同时通过 [DownloadHistoryRepository] 将任务状态写入本地历史。
 *
 * 提供单页 [download] 与多页 [downloadAllPages] 下载入口，支持 Android 16 实时动态胶囊通知。
 */
class DownloadRepository internal constructor(
    private val httpClient: HttpClient = HttpClient(),
    private val saver: IllustFileSaver = IllustSaver(),
    private val historyRepository: DownloadHistoryRepository? = null,
    private val notifier: DownloadNotificationSink = DownloadNotifier(),
    private val settingsRepository: SettingsRepository,
    /** 流式下载大小上限（字节），防恶意/异常服务器无限写盘；默认与更新器上限对齐。 */
    private val maxDownloadBytes: Long = DEFAULT_MAX_DOWNLOAD_BYTES,
    /** 脚本文件名求值引擎：生产默认走 WebView（主线程），单测注入替身。 */
    private val nameEvaluator: JsNameEvaluator = WebViewJsNameEvaluator,
    /** SAF 目录选择器：未授权时在保存流程中拉起；单测注入替身。 */
    private val safTreePicker: SafTreePicker = AndroidSafTreePicker,
    /** SAF 保存器工厂：生产默认走 DocumentsContract；单测注入内存替身。 */
    private val safSaverFactory: (SafTreeUriStore) -> IllustFileSaver = { store ->
        SafIllustSaver(AndroidSafDocumentTree(), store)
    },
    private val completionJournal: DownloadCompletionJournal?,
    private val startupRecovery: Deferred<Unit>,
) {
    constructor(
        httpClient: HttpClient = HttpClient(),
        saver: IllustFileSaver = IllustSaver(),
        historyRepository: DownloadHistoryRepository? = null,
        notifier: DownloadNotificationSink = DownloadNotifier(),
        settingsRepository: SettingsRepository,
        maxDownloadBytes: Long = DEFAULT_MAX_DOWNLOAD_BYTES,
        nameEvaluator: JsNameEvaluator = WebViewJsNameEvaluator,
        safTreePicker: SafTreePicker = AndroidSafTreePicker,
        safSaverFactory: (SafTreeUriStore) -> IllustFileSaver = { store ->
            SafIllustSaver(AndroidSafDocumentTree(), store)
        },
    ) : this(
        httpClient = httpClient,
        saver = saver,
        historyRepository = historyRepository,
        notifier = notifier,
        settingsRepository = settingsRepository,
        maxDownloadBytes = maxDownloadBytes,
        nameEvaluator = nameEvaluator,
        safTreePicker = safTreePicker,
        safSaverFactory = safSaverFactory,
        completionJournal = null,
        startupRecovery = CompletableDeferred(Unit),
    )

    /** SAF 目录授权状态：与设置页共用 `saf_tree_uri` 键。 */
    private val safTreeUriStore: SafTreeUriStore = SettingsSafTreeUriStore(settingsRepository)

    /**
     * 实际落盘入口：按 [SettingsRepository.saveMode] 在 MediaStore 与 SAF 之间路由。
     * saveMode 为 0（默认）时完全等价于直接调用注入的 [saver]，既有行为与单测口径不变。
     */
    private val routedSaver: IllustFileSaver = SaveModeSaver(
        modeProvider = { SaveMode.fromStorageValue(settingsRepository.saveMode) },
        mediaStoreSaver = saver,
        safSaver = safSaverFactory(safTreeUriStore),
        treeUriStore = safTreeUriStore,
        treePicker = safTreePicker,
    )
    // P-5：任务状态变更事件（下载中/成功/失败写入历史后发出）。
    // UI 层收集后触发列表刷新，替代秒级全表轮询；tryEmit 无订阅者时丢弃（刷新非关键路径）。
    private val _taskEventFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val taskEventFlow: SharedFlow<Unit> = _taskEventFlow.asSharedFlow()

    /**
     * 实例级动态并发门控：跨所有并发 download / downloadAllPages / retry 调用共享
     * [SettingsRepository.maxRunningTask] 上限，避免多次批量下载叠乘放大并发数。
     */
    private val downloadGate = DynamicConcurrencyGate(
        limitProvider = { coerceParallelTasks(settingsRepository.maxRunningTask) },
        capacityVersion = settingsRepository.changeVersion,
    )

    /** 正在进行中的历史记录重试；同一记录不可并发重试，终态或取消后释放。 */
    private val activeRetryIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    private fun notifyTaskChanged() {
        _taskEventFlow.tryEmit(Unit)
    }

    /**
     * 通知是尽力而为的外部副作用：系统通知服务异常只记录，不改变已落盘文件、
     * 历史终态、重试占用或协程取消。此方法为同步调用，不提供挂起点。
     */
    private fun notifyProgressBestEffort(id: Long, title: String, current: Int, total: Int) {
        try {
            notifier.notifyProgress(id, title, current, total)
        } catch (error: Exception) {
            Napier.w("发送下载进度通知失败 illustId=$id progress=$current/$total", error)
        }
    }

    private fun notifyFinishedBestEffort(id: Long, title: String, successCount: Int, failedCount: Int) {
        try {
            notifier.notifyFinished(id, title, successCount, failedCount)
        } catch (error: Exception) {
            Napier.w("发送下载完成通知失败 illustId=$id success=$successCount failed=$failedCount", error)
        }
    }

    private fun cancelNotificationBestEffort(id: Long) {
        try {
            notifier.cancel(id)
        } catch (error: Exception) {
            Napier.w("清理下载通知失败 illustId=$id", error)
        }
    }

    /**
     * 下载指定作品的指定页原图并保存到本地。
     *
     * 下载前先将任务以 [Downloading][DownloadStatus.Downloading] 状态写入历史，
     * 完成后更新为 [Success][DownloadStatus.Success] 或 [Failed][DownloadStatus.Failed]。
     *
     * @param illust 目标作品
     * @param pageIndex 页码，单页作品传 0
     * @return 包含最终状态与保存路径/错误信息的下载任务
     */
    suspend fun download(illust: Illust, pageIndex: Int): DownloadTask =
        downloadPage(illust, pageIndex).task

    /**
     * 单页下载的实现（不放保活、不发通知之外的差异）。
     *
     * 多页作品逐页执行时由 [downloadAllPages] 统一占用保活与进度通知，
     * 因此这里的 keepAlive / notify 只在单页作品上开启，与历史行为一致。
     */
    private suspend fun downloadPage(illust: Illust, pageIndex: Int): TaskOutcome {
        // 原图地址与文件名来自详情元数据；缺失属于当前页失败，不能让解析异常绕过任务状态机。
        var remoteUrl = ""
        var fileName = ""
        var metadataFailure: Exception? = null
        try {
            remoteUrl = resolveOriginalUrl(illust, pageIndex)
            fileName = resolveFileName(illust, pageIndex, remoteUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            metadataFailure = e
        }
        val (subDir, customBasePath) = resolveSubDirAndBasePath(illust)
        // 历史仓库从文件名恢复页码；保留 . 后缀，未知扩展名在重试前不会冒充可保存图片。
        if (fileName.isBlank()) fileName = "${illust.id}_p$pageIndex.unknown"
        val singlePageTask = illust.pageCount <= 1
        val pendingTask = DownloadTask(
            illustId = illust.id,
            pageIndex = pageIndex,
            remoteUrl = remoteUrl,
            fileName = fileName,
            status = DownloadStatus.Downloading,
        )

        return runTask(
            history = downloadTaskHistoryOf(pendingTask, illust),
            errorCode = AppErrorKind.DOWNLOAD_FAILED.code,
            keepAlive = singlePageTask,
            notifyProgress = singlePageTask,
            notifyFinishedResult = singlePageTask,
            throwOnFailure = false,
            requireExistingHistory = false,
        ) {
            // 在 runTask 的异常边界内结束该页，记录稳定的 Failed 结果并释放保活、历史与通知。
            metadataFailure?.let { throw it }
            val tempPath = downloadToTempFile(remoteUrl, prefix = "dl_temp_${illust.id}_${pageIndex}_")
            try {
                routedSaver.saveFromTempFile(fileName, tempPath, subDir = subDir, customBasePath = customBasePath)
                    .also { Napier.d("下载完成 path=$it") }
            } finally {
                deleteTempFileQuietly(tempPath)
            }
        }
    }

    /**
     * 下载作品全部页原图并保存到本地。
     *
     * 按页码顺序受控并发下载（支持根据设置限制并发度），实时向系统状态栏发送 Android 16 动态胶囊进度通知。
     *
     * @param illust 目标作品
     * @param onProgress 进度回调，参数为 (已完成数量, 总页数)
     * @return 按原页码顺序排列的下载任务列表
     */
    suspend fun downloadAllPages(
        illust: Illust,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null,
    ): List<DownloadTask> = coroutineScope {
        val total = illust.pageCount
        if (total <= 0) return@coroutineScope emptyList()
        // 多页才由聚合层统一占用保活并只发一次结束通知；
        // 单页作品交给 downloadPage 走单任务路径，避免同一作品被通知两次。
        val aggregate = total > 1
        // 页级扇出与 IO 级门控共用 [SettingsRepository.maxRunningTask] 这一个来源；
        // 不再接受调用方自带的并发参数，避免两套上限互相覆盖导致设置项形同虚设。
        // 页级额度也必须随设置版本动态重读，不能用启动时固定额度的信号量挡住已调高的全局名额。
        val pageGate = DynamicConcurrencyGate(
            limitProvider = { coerceParallelTasks(settingsRepository.maxRunningTask) },
            capacityVersion = settingsRepository.changeVersion,
        )
        val progressMutex = Mutex()
        var completedCount = 0

        try {
            // 取得保活后立刻进入 finally 保护范围，覆盖初始进度通知与后续任何失败/取消。
            if (aggregate) {
                com.perol.pixez.shared.platform.PlatformDownloadKeeper.acquire(illust.id)
                notifyProgressBestEffort(illust.id, illust.title, 0, total)
            }
            val deferredTasks = (0 until total).map { pageIndex ->
                async {
                    val outcome = pageGate.withPermit {
                        downloadPage(illust, pageIndex)
                    }
                    progressMutex.withLock {
                        completedCount++
                        val current = completedCount
                        onProgress?.invoke(current, total)
                        if (aggregate) notifyProgressBestEffort(illust.id, illust.title, current, total)
                    }
                    outcome.task
                }
            }
            val results = deferredTasks.awaitAll()
            if (aggregate) {
                val successCount = results.count { it.status == DownloadStatus.Success }
                val failedCount = results.count { it.status == DownloadStatus.Failed }
                notifyFinishedBestEffort(illust.id, illust.title, successCount, failedCount)
            }
            results
        } catch (e: CancellationException) {
            if (aggregate) cancelNotificationBestEffort(illust.id)
            throw e
        } finally {
            if (aggregate) com.perol.pixez.shared.platform.PlatformDownloadKeeper.release(illust.id)
        }
    }

    /**
     * 根据已有历史记录重试下载。
     *
     * 直接使用历史记录中保存的远程 URL 与文件名，避免调用方必须持有完整的 [Illust] 对象。
     * 重试会覆盖原历史记录的状态（成功或失败）。
     *
     * @param history 待重试的下载历史记录
     * @return 包含最终状态的下载任务
     */
    suspend fun retry(history: DownloadTaskHistory): DownloadTask {
        // 重试必须对应已持久化的历史记录；ID 不合法时 saveTask 会插入新行，导致重复历史。
        require(history.id > 0) { "重试必须基于已持久化的历史记录" }
        historyRepository ?: throw IllegalStateException("重试功能需要数据库依赖")
        val retryId = history.id
        if (!activeRetryIds.add(retryId)) throw DownloadRetryInProgressException(retryId)

        return try {
            val (subDir, customBasePath) = resolveSubDirAndBasePath(
                userName = history.userName,
                userId = history.userId,
                sanityLevel = history.sanityLevel,
            )

            runTask(
                history = history,
                errorCode = AppErrorKind.DOWNLOAD_FAILED.code,
                // 重试与首次下载同样占用保活（大文件重试不再裸跑），但不额外发通知，保持原有静默语义。
                keepAlive = true,
                notifyProgress = false,
                notifyFinishedResult = false,
                throwOnFailure = true,
                requireExistingHistory = true,
            ) {
                val tempPath = downloadToTempFile(history.remoteUrl, prefix = "dl_retry_${history.illustId}_${history.pageIndex}_")
                try {
                    routedSaver.saveFromTempFile(
                        FileNamePolicy.requireSafeBaseName(history.fileName),
                        tempPath,
                        subDir = subDir,
                        customBasePath = customBasePath,
                    ).also { Napier.d("重试下载完成 path=$it") }
                } finally {
                    deleteTempFileQuietly(tempPath)
                }
            }.task
        } finally {
            activeRetryIds.remove(retryId)
        }
    }

    /**
     * 删除下载临时文件（尽力而为，绝不抛出）：保存成功时文件已被平台实现消费，
     * 未消费或保存失败时由该兜底清理负责，删除失败只记录日志，不覆盖调用方的真实结果。
     *
     * 使用 [NonCancellable]：任务被取消时临时文件同样不能残留。
     */
    private suspend fun deleteTempFileQuietly(tempPath: Path) {
        withContext(NonCancellable) {
            runCatching { FileSystem.SYSTEM.delete(tempPath, mustExist = false) }
                .onFailure { Napier.w("清理下载临时文件失败 path=$tempPath", it) }
        }
    }

    /**
     * 流式下载图片至应用缓存唯一临时文件，全局受 [downloadGate] 并发限制，
     * 并复用 [StreamingDownload] 完成状态检查、大小预检与 64KB 分块落盘。
     */
    private suspend fun downloadToTempFile(url: String, prefix: String): Path {
        val mirrorHost = settingsRepository.pictureSource
        val mappedUrl = url.mapToPictureSource(mirrorHost)
        val trustedUrl = com.perol.pixez.shared.network.TrustedUrlPolicy.imageUrl(mappedUrl, mirrorHost)
        val tempPath = StreamingDownload.createUniqueTempFile(
            directory = getAppCacheDirectory(),
            prefix = prefix,
            suffix = ".tmp",
        )
        return downloadGate.withPermit {
            httpClient.prepareGet(trustedUrl) {
                header("Referer", PixivHosts.PIXIV_APP_API)
            }.execute { response ->
                StreamingDownload.writeResponseToFile(
                    response = response,
                    targetFile = tempPath,
                    maxBytes = maxDownloadBytes,
                    failureLabel = "下载图片失败",
                )
            }
        }
    }

    /**
     * 解析作品指定页的原图 URL。
     *
     * 单页作品优先使用 [Illust.metaSinglePage]；多页作品使用 [Illust.metaPages]。
     */
    private fun resolveOriginalUrl(illust: Illust, pageIndex: Int): String {
        if (pageIndex < 0 || pageIndex >= illust.pageCount) {
            throw IllegalArgumentException("页码越界: pageCount=${illust.pageCount}, pageIndex=$pageIndex")
        }

        if (illust.pageCount == 1) {
            val single = illust.metaSinglePage?.originalImageUrl
            if (!single.isNullOrBlank()) return single
        }

        val page = illust.metaPages.getOrNull(pageIndex)
            ?: throw IllegalStateException("无法获取作品页信息: index=$pageIndex")
        val original = page.imageUrls?.original
            ?: throw IllegalStateException("无法获取原图 URL: index=$pageIndex")
        return original
    }

    /**
     * 构建保存文件名：支持用户自定义模板。
     * 默认格式：`{illust_id}_p{part}.{ext}`。
     * 支持占位符：`{illust_id}`, `{title}`, `{user_id}`, `{user_name}`, `{author}`, `{part}`, `{create_date}`, `{width}x{height}`, `{width}`, `{height}`。
     */
    fun buildFileName(illust: Illust, pageIndex: Int, remoteUrl: String): String {
        val ext = extractExtension(remoteUrl)
        val template = settingsRepository.format.trim().takeUnless { it.isBlank() } ?: DEFAULT_NAME_FORMAT
        var name = template
            .replace("{illust_id}", illust.id.toString())
            .replace("{title}", FileNamePolicy.sanitizeSegment(illust.title))
            .replace("{user_id}", illust.user.id.toString())
            .replace("{user_name}", FileNamePolicy.sanitizeSegment(illust.user.name))
            .replace("{author}", FileNamePolicy.sanitizeSegment(illust.user.name))
            .replace("{part}", pageIndex.toString())
            .replace("{create_date}", FileNamePolicy.sanitizeSegment(illust.createDate.take(10)))
            .replace("{width}x{height}", "${illust.width}x${illust.height}")
            .replace("{width}", illust.width.toString())
            .replace("{height}", illust.height.toString())

        // 如果多页作品且用户自定义格式未包含 {part}，智能追加 _p{index} 避免多图同名相互覆盖
        if (illust.pageCount > 1 && !template.contains("{part}")) {
            name = "${name}_p$pageIndex"
        }
        val safeName = FileNamePolicy.sanitizeSegment(name)
        return "${safeName}.${ext}"
    }

    /**
     * 解析最终保存文件名：脚本模式优先，脚本未启用 / 不可用 / 返回空时回落 [buildFileName] 模板。
     *
     * 契约（与上游 Flutter 版一致）：脚本返回值即最终文件名（含扩展名），
     * **不追加扩展名、不过滤非法字符**；因此含 `/`、`..` 或控制字符的返回值会在保存阶段
     * 被 [FileNamePolicy.requireSafeBaseName] 拒绝，表现为下载失败而不是静默改名。
     */
    suspend fun resolveFileName(illust: Illust, pageIndex: Int, remoteUrl: String): String {
        val scriptName = evaluateScriptFileName(illust, pageIndex, extractExtension(remoteUrl))
        return scriptName ?: buildFileName(illust, pageIndex, remoteUrl)
    }

    /**
     * 执行脚本文件名；未启用、脚本为空或引擎失败/返回空时返回 null（调用方回落模板）。
     *
     * [mime] 为不带前导点的扩展名（jpg / png / gif / zip）。
     * 脚本为空时把 [SettingsRepository.fileNameEval] 自愈复位为 false，避免开关长期悬空。
     */
    private suspend fun evaluateScriptFileName(illust: Illust, pageIndex: Int, mime: String): String? {
        val script = settingsRepository.nameEval
        if (FileNameEvalPolicy.requiresSelfHeal(settingsRepository.fileNameEval, script)) {
            settingsRepository.fileNameEval = false
        }
        if (!FileNameEvalPolicy.scriptActive(settingsRepository.fileNameEval, script)) return null
        val raw = suspendRunCatchingNonCancel {
            nameEvaluator.eval(IllustEvalPayload.of(illust), script, pageIndex, mime)
        }.onFailure { Napier.w("脚本文件名求值失败 illustId=${illust.id} page=$pageIndex", it) }
            .getOrNull()
        return FileNameEvalPolicy.acceptScriptResult(raw)
    }

    private fun resolveSubDirAndBasePath(
        userName: String,
        userId: Long,
        sanityLevel: Int?,
        xRestrict: Int = 0,
    ): Pair<String?, String?> {
        val authorSegment = if (settingsRepository.singleFolder == false && userName.isNotBlank() && userId > 0) {
            "${FileNamePolicy.sanitizeSegment(userName)}_${userId}"
        } else null
        val isNsfw = settingsRepository.overSanityLevelFolder == true &&
            ((sanityLevel ?: 0) > 4 || xRestrict > 0)
        val subDir = when {
            isNsfw && authorSegment != null -> "NSFW_${authorSegment}"
            isNsfw -> "NSFW"
            else -> authorSegment
        }
        val customBasePath = settingsRepository.storePath?.takeUnless { it.isBlank() }
        return subDir to customBasePath
    }

    private fun resolveSubDirAndBasePath(illust: Illust): Pair<String?, String?> =
        resolveSubDirAndBasePath(
            userName = illust.user.name,
            userId = illust.user.id,
            sanityLevel = illust.sanityLevel,
            xRestrict = illust.xRestrict,
        )

    /**
     * 保存动图原始 ZIP 压缩包，写入下载历史并发送系统通知。
     */
    suspend fun saveUgoiraZip(illust: Illust, bytes: ByteArray, zipUrl: String): String =
        runUgoiraSaveTask(illust, zipUrl) { fileName, subDir, customBasePath ->
            routedSaver.save(fileName, bytes, subDir = subDir, customBasePath = customBasePath)
        }

    /**
     * 从已下载的临时 zip 文件保存动图作品（架构审查 中-15）：
     * 经 [IllustSaver.saveFromTempFile] 流式复制落盘，zip 不整体读入堆内存；
     * 来源临时文件在保存成功后被平台实现消费（删除），保存失败时由本方法兜底删除，绝不留残骸。
     */
    suspend fun saveUgoiraZipFromFile(illust: Illust, zipPath: Path, zipUrl: String): String =
        try {
            runUgoiraSaveTask(illust, zipUrl) { fileName, subDir, customBasePath ->
                routedSaver.saveFromTempFile(fileName, zipPath, subDir = subDir, customBasePath = customBasePath)
            }
        } finally {
            deleteTempFileQuietly(zipPath)
        }

    /**
     * 动图保存任务公共生命周期：写历史 → 执行保存 → 回写成功/失败状态与通知。
     * [saveAction] 收到已解析的文件名与目标子目录/自定义基准路径，返回保存后的可读路径。
     */
    private suspend fun runUgoiraSaveTask(
        illust: Illust,
        zipUrl: String,
        saveAction: suspend (fileName: String, subDir: String?, customBasePath: String?) -> String,
    ): String {
        val fileName = evaluateScriptFileName(illust, pageIndex = 0, mime = "zip")
            ?: "${illust.id}_ugoira.zip"
        val (subDir, customBasePath) = resolveSubDirAndBasePath(illust)
        val pendingTask = DownloadTask(
            illustId = illust.id,
            pageIndex = 0,
            remoteUrl = zipUrl,
            fileName = fileName,
            status = DownloadStatus.Downloading,
        )

        return runTask(
            history = downloadTaskHistoryOf(pendingTask, illust),
            errorCode = AppErrorKind.UGOIRA_SAVE_FAILED.code,
            keepAlive = true,
            notifyProgress = true,
            notifyFinishedResult = true,
            throwOnFailure = true,
            requireExistingHistory = false,
        ) {
            saveAction(fileName, subDir, customBasePath)
                .also { Napier.d("动图 Zip 保存完成 path=$it") }
        }.savedPath
    }

    /**
     * 下载/保存任务的唯一执行体：占用保活 → 写历史 → 落盘 → 回写终态 → 发通知。
     *
     * 四类入口只在参数与「保存动作」上不同：
     * - [keepAlive]：是否占用前台保活（多页批量由聚合层统一占用，逐页不重复占用）
     * - [notifyProgress]：是否发送进度/取消通知（重试保持静默）
     * - [notifyFinishedResult]：是否由本次执行发送结束通知（批量只在聚合层发一次）
     * - [throwOnFailure]：失败向上抛出（重试/动图）还是返回 Failed 任务（信息流下载）
     * - [requireExistingHistory]：重试必须更新现存行，行不存在或状态写入失败时在网络前终止
     */
    private suspend fun runTask(
        history: DownloadTaskHistory,
        errorCode: String,
        keepAlive: Boolean,
        notifyProgress: Boolean,
        notifyFinishedResult: Boolean,
        throwOnFailure: Boolean,
        requireExistingHistory: Boolean,
        saveAction: suspend () -> String,
    ): TaskOutcome {
        startupRecovery.await()
        val illustId = history.illustId
        val pendingTask = DownloadTask(
            illustId = illustId,
            pageIndex = history.pageIndex,
            remoteUrl = history.remoteUrl,
            fileName = history.fileName,
            status = DownloadStatus.Downloading,
        )

        if (keepAlive) com.perol.pixez.shared.platform.PlatformDownloadKeeper.acquire(illustId)

        // 历史记录 ID；初始写入失败时保持原值（0 表示无法回写状态）。
        var historyId = history.id
        var ownsHistoryAttempt = false
        // 文件保存完成后，后续收尾异常不得再进入下载失败分支覆盖终态。
        var completedSavePath: String? = null
        return try {
            // 初始通知也处于保活释放与失败状态机之内，系统通知异常不得阻断历史创建。
            if (notifyProgress) notifyProgressBestEffort(illustId, history.title, 0, 1)
            if (requireExistingHistory) {
                val repository = checkNotNull(historyRepository) { "重试功能需要数据库依赖" }
                val startResult = withContext(NonCancellable) {
                    repository.markRetryStarted(history)
                }
                when (startResult) {
                    RetryStartResult.Started -> Unit
                    RetryStartResult.NotFound -> error("下载历史已删除，无法重试: id=${history.id}")
                    RetryStartResult.StatusChanged -> error("下载记录状态已变更，无法重试: id=${history.id}")
                }
                ownsHistoryAttempt = true
            } else {
                // 新行一旦提交，取消也可能在返回值送达前截断协程；在安全区取得并保存行号，
                // 后续取消/失败才能把这条 Downloading 记录结束为 Failed，而不是留下无主记录。
                withContext(NonCancellable) {
                    historyRepository?.saveTask(history.copy(status = DownloadStatus.Downloading))?.let {
                        historyId = it.id
                        ownsHistoryAttempt = it.id > 0L
                    }
                }
            }
            notifyTaskChanged()

            // 文件已实际保存后，历史/通知收尾失败不能把这次保存改报为下载失败并诱导重复保存。
            val savedPath = saveAction()
            completedSavePath = savedPath
            val successTask = pendingTask.copy(status = DownloadStatus.Success)
            if (historyId > 0 && historyRepository != null) {
                val completedHistory = history.copy(id = historyId, status = DownloadStatus.Success)
                withContext(NonCancellable) {
                    completionJournal?.let { journal ->
                        suspendRunCatchingNonCancel {
                            journal.recordCompletedTask(completedHistory)
                        }.onFailure { journalError ->
                            Napier.e("文件已保存但写入下载完成日志失败 historyId=$historyId", journalError)
                        }
                    }
                    suspendRunCatchingNonCancel {
                        historyRepository.saveTask(completedHistory)
                    }.onSuccess {
                        completionJournal?.let { journal ->
                            suspendRunCatchingNonCancel {
                                journal.removeCompletedTask(historyId)
                            }.onFailure { journalError ->
                                Napier.e("下载成功历史已写入但清理完成日志失败 historyId=$historyId", journalError)
                            }
                        }
                    }.onFailure { saveError ->
                        Napier.e("文件已保存但回写下载成功历史失败 historyId=$historyId", saveError)
                    }
                }
            }
            notifyTaskChanged()
            // 成功历史持久化与刷新事件之后才发系统通知；通知失败只记录，不改报下载失败。
            if (notifyFinishedResult) notifyFinishedBestEffort(illustId, history.title, 1, 0)
            TaskOutcome(successTask, savedPath)
        } catch (e: CancellationException) {
            if (completedSavePath != null) throw e
            // 协程取消时把已创建的 Downloading 历史记录标为 Failed，防止任务永久卡在 Downloading 态，再原样上抛取消信号。
            if (ownsHistoryAttempt && historyId > 0) {
                withContext(NonCancellable) {
                    suspendRunCatchingNonCancel {
                        historyRepository?.saveTask(history.copy(id = historyId, status = DownloadStatus.Failed))
                    }.onFailure { saveError ->
                        Napier.w("下载取消时更新历史状态失败 historyId=$historyId", saveError)
                    }
                }
            }
            notifyTaskChanged()
            if (notifyProgress) cancelNotificationBestEffort(illustId)
            throw e
        } catch (e: Exception) {
            if (completedSavePath != null) throw e
            Napier.e("下载任务失败 illustId=$illustId page=${history.pageIndex}", e)
            val failedTask = pendingTask.copy(
                status = DownloadStatus.Failed,
                // 高-6b：task.error 只存稳定错误码（原始异常细节仅供上方 Napier 日志）。
                error = (e as? PixivApiException)?.errorKind?.code ?: errorCode,
            )
            if (ownsHistoryAttempt && historyId > 0) {
                // 回写失败需记录并附加到原始异常，避免失败状态静默丢失。
                suspendRunCatchingNonCancel {
                    historyRepository?.saveTask(history.copy(id = historyId, status = DownloadStatus.Failed))
                }.onFailure { saveError ->
                    Napier.e("下载失败时回写历史失败 historyId=$historyId", saveError)
                    e.addSuppressed(saveError)
                }
            }
            notifyTaskChanged()
            if (notifyFinishedResult) notifyFinishedBestEffort(illustId, history.title, 0, 1)
            if (throwOnFailure) throw e
            TaskOutcome(failedTask, savedPath = "")
        } finally {
            if (keepAlive) com.perol.pixez.shared.platform.PlatformDownloadKeeper.release(illustId)
        }
    }

    /** 单次任务执行的产物：最终状态 + 落盘路径（失败时为占位空串）。 */
    private data class TaskOutcome(val task: DownloadTask, val savedPath: String)

    /**
     * 从 URL 路径中提取扩展名；提取失败或不在白名单时返回 jpg。
     */
    private fun extractExtension(url: String): String {
        val path = runCatching { Url(url).encodedPath }.getOrDefault("")
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in SUPPORTED_EXTENSIONS) ext else "jpg"
    }

    companion object {
        private val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp")

        /** 单次流式下载的最大字节数（256MB），与更新器 MAX_UPDATE_BYTES 对齐。 */
        const val DEFAULT_MAX_DOWNLOAD_BYTES: Long = 256L * 1024 * 1024

        /**
         * 并发下载上限（含）：设置项档位与运行时夹取的唯一权威（架构审查 R5）。
         *
         * 设置页选项、仓库夹取范围都从本常量派生，不得另存一份字面量。
         */
        const val MAX_PARALLEL_TASKS: Int = 6

        /** 并发下载可选档位，设置页应从本列表派生选项。 */
        val PARALLEL_TASK_OPTIONS: List<Int> = (1..MAX_PARALLEL_TASKS).toList()

        /** 把任意并发设置值夹取到合法区间 [1, MAX_PARALLEL_TASKS]。 */
        fun coerceParallelTasks(value: Int): Int = value.coerceIn(1, MAX_PARALLEL_TASKS)
    }
}
