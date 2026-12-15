package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.cache.IllustMemoryCache
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.PixivHosts
import com.perol.pixez.shared.network.StreamingDownload
import com.perol.pixez.shared.network.TrustedUrlPolicy
import com.perol.pixez.shared.platform.mapToPictureSource

import com.perol.pixez.shared.data.model.CommentResponse
import com.perol.pixez.shared.data.model.FollowIllusts
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustDetailResponse
import com.perol.pixez.shared.data.model.IllustSeriesWithIdModel
import com.perol.pixez.shared.data.model.Ranking
import com.perol.pixez.shared.data.model.Recommend
import com.perol.pixez.shared.data.model.UgoiraMetadataResponse
import com.perol.pixez.shared.data.model.Walkthrough
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.http.Parameters
import kotlin.concurrent.Volatile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

/**
 * 插画作品仓库：推荐、排行榜、作品详情等 app-api 业务接口。
 * Pixivision 特辑抓取/解析已拆分至 [PixivisionRepository]（架构审查 中-7）。
 */
class IllustRepository(
    private val apiClient: HttpClient,
    downloadClient: HttpClient? = null,
    private val settingsRepository: SettingsRepository,
    private val maxUgoiraZipBytes: Long = DownloadRepository.DEFAULT_MAX_DOWNLOAD_BYTES,
    private val illustCache: IllustMemoryCache = IllustMemoryCache(),
    sessionCache: SessionCache? = null,
) {
    /**
     * 下载专用客户端：仅当 ugoira 下载链路真正被调用时才创建。
     *
     * 调用方未注入时首次下载才新建引擎；推荐、排行榜、详情等不涉及下载的调用方
     * （例如小组件刷新）永不创建 Ktor 引擎，避免每次刷新新建一个从不关闭的客户端。
     */
    private val lazyDownloadClient: HttpClient by lazy { downloadClient ?: HttpClient() }

    init {
        // 会话缓存接缝：账号身份变化时由 SessionCache 统一失效本仓库全部内存缓存。
        sessionCache?.register { clearMemoryCache() }
    }

    @Volatile
    private var cachedRecommendedResponse: Recommend? = null

    @Volatile
    private var cachedWalkthroughResponse: Walkthrough? = null

    private val recommendedMutex = Mutex()
    private val walkthroughMutex = Mutex()

    /**
     * 保护推荐/匿名推荐响应快照与共享 LRU 的会话代次检查。
     * 锁顺序固定为 cacheStateLock → LRU 内部锁；失效时在同一个临界区清空两者。
     */
    private val cacheStateLock = Any()

    /**
     * 清空全部内存缓存（高-5 缓存清理缺失修复）：推荐/匿名推荐响应与插画 LRU 一并失效；
     * Spotlight 列表与详情 LRU 随中-7 拆分迁至 [PixivisionRepository.clearMemoryCache]，
     * 跨页恢复快照自本版本起由 UI 层恢复缓存承载（ui/state IllustFeedRestore / RankingFeedRestore），
     * 不再归仓库管理。生产接入点为账号身份变化（AccountRepository.logout / switchAccount）。
     */
    suspend fun clearMemoryCache() {
        synchronized(cacheStateLock) {
            cachedRecommendedResponse = null
            cachedWalkthroughResponse = null
            illustCache.clearNow()
        }
    }

    /**
     * 将单个插画作品存入内存缓存（容量与淘汰规则见 [IllustMemoryCache]）。
     */
    suspend fun cacheIllust(illust: Illust) {
        illustCache.put(illust)
    }

    /**
     * 将批量插画作品存入内存缓存。
     */
    suspend fun cacheIllusts(illusts: Iterable<Illust>) {
        illustCache.putAll(illusts)
    }

    /**
     * 根据 ID 获取已在内存缓存中的插画作品，若未缓存则返回 null。
     * 读取不可变快照，保障高并发安全且无锁开销。
     */
    fun getCachedIllust(illustId: Long): Illust? = illustCache.get(illustId)

    /**
     * 获取首页推荐插画响应（含 nextUrl），默认使用内存缓存，通过 [forceRefresh] 触发强制刷新。
     */
    suspend fun getRecommendedResponse(
        nextUrl: String? = null,
        forceRefresh: Boolean = false,
    ): Recommend = networkCall("获取推荐插画失败") {
        if (!nextUrl.isNullOrBlank()) {
            val cacheGeneration = illustCache.generation()
            val response: Recommend = apiClient.pagedRequest(nextUrl) {
                apiClient.get("/v1/illust/recommended") {
                    parameter("filter", "for_ios")
                    parameter("include_ranking_label", "true")
                }.body()
            }
            illustCache.putAllIfGeneration(cacheGeneration, response.illusts)
            return@networkCall response
        }
        firstPageCached(
            forceRefresh = forceRefresh,
            mutex = recommendedMutex,
            readCache = { cachedRecommendedResponse },
            writeCache = { cachedRecommendedResponse = it },
            fetch = {
                val response: Recommend = apiClient.pagedRequest(null) {
                    apiClient.get("/v1/illust/recommended") {
                        parameter("filter", "for_ios")
                        parameter("include_ranking_label", "true")
                    }.body()
                }
                response
            },
            illustsOf = { it.illusts },
        )
    }

    /**
     * 获取首页推荐插画列表，默认使用内存缓存，通过 [forceRefresh] 触发强制刷新。
     */
    suspend fun getRecommended(forceRefresh: Boolean = false): List<Illust> =
        getRecommendedResponse(nextUrl = null, forceRefresh = forceRefresh).illusts

    /**
     * 获取未登录 walkthrough 匿名推荐插画响应（含 nextUrl），默认使用内存缓存，通过 [forceRefresh] 触发强制刷新。
     */
    suspend fun getWalkthroughResponse(
        nextUrl: String? = null,
        forceRefresh: Boolean = false,
    ): Walkthrough = networkCall("获取匿名推荐插画失败") {
        if (!nextUrl.isNullOrBlank()) {
            val cacheGeneration = illustCache.generation()
            val response: Walkthrough = apiClient.pagedRequest(nextUrl) {
                apiClient.get("/v1/walkthrough/illusts").body()
            }
            illustCache.putAllIfGeneration(cacheGeneration, response.illusts)
            return@networkCall response
        }
        firstPageCached(
            forceRefresh = forceRefresh,
            mutex = walkthroughMutex,
            readCache = { cachedWalkthroughResponse },
            writeCache = { cachedWalkthroughResponse = it },
            fetch = {
                val response: Walkthrough = apiClient.pagedRequest(null) {
                    apiClient.get("/v1/walkthrough/illusts").body()
                }
                response
            },
            illustsOf = { it.illusts },
        )
    }

    /**
     * 获取未登录 walkthrough 匿名推荐插画列表，默认使用内存缓存，通过 [forceRefresh] 触发强制刷新。
     */
    suspend fun getWalkthroughIllusts(forceRefresh: Boolean = false): List<Illust> =
        getWalkthroughResponse(nextUrl = null, forceRefresh = forceRefresh).illusts

    /**
     * 首屏响应的双检缓存：缓存命中直接返回，未命中则在 [mutex] 内二次检查后请求、写缓存并回填插画 LRU。
     *
     * [forceRefresh] 为 true 时跳过读缓存但仍持锁请求并覆盖缓存；缓存命中时不发请求。
     *
     * @param readCache 读取当前缓存快照
     * @param writeCache 回填缓存快照（与 LRU 在同一会话代次校验内）
     * @param fetch 首屏请求
     * @param illustsOf 从响应中取出插画列表，用于写入插画 LRU
     *
     * 代次在请求前捕获：账号失效清空缓存后，此前发出的迟到响应仍返回给原调用者，
     * 但不能覆盖新会话的响应快照，也不得回填插画 LRU。
     */
    private suspend fun <T : Any> firstPageCached(
        forceRefresh: Boolean,
        mutex: Mutex,
        readCache: () -> T?,
        writeCache: (T) -> Unit,
        fetch: suspend () -> T,
        illustsOf: (T) -> List<Illust>,
    ): T {
        if (!forceRefresh) {
            // 命中读取也须与失效互斥：读到旧快照后不能越过已完成的账号切换再把旧数据交出去。
            synchronized(cacheStateLock) { readCache() }?.let { return it }
        }
        return mutex.withLock {
            val cached = if (forceRefresh) null else synchronized(cacheStateLock) { readCache() }
            if (cached != null) {
                cached
            } else {
                val cacheGeneration = synchronized(cacheStateLock) { illustCache.generation() }
                val response = fetch()
                val illusts = illustsOf(response)
                synchronized(cacheStateLock) {
                    if (illustCache.putAllIfGeneration(cacheGeneration, illusts)) {
                        writeCache(response)
                    }
                }
                response
            }
        }
    }

    /**
     * 获取排行榜插画响应（含 nextUrl）。
     *
     * @param mode 排行榜模式，如 day、week、month、day_male、day_female 等。
     * @param date 日期，格式 yyyy-MM-dd；为空则取最新。
     * @param nextUrl 分页 URL，非空时优先请求下一页。
     */
    suspend fun getRankingResponse(
        mode: String,
        date: String? = null,
        nextUrl: String? = null,
    ): Ranking = networkCall("获取排行榜失败 mode=$mode") {
        val cacheGeneration = illustCache.generation()
        val response: Ranking = apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v1/illust/ranking") {
                parameter("filter", "for_android")
                parameter("mode", mode)
                if (!date.isNullOrBlank()) {
                    parameter("date", date)
                }
            }.body()
        }
        illustCache.putAllIfGeneration(cacheGeneration, response.illusts)
        response
    }

    /**
     * 获取排行榜插画列表（兼容旧调用）。
     */
    suspend fun getRanking(mode: String, date: String? = null): List<Illust> =
        getRankingResponse(mode = mode, date = date).illusts

    /**
     * 获取关注用户最新插画响应（含 nextUrl）。
     *
     * @param restrict 可见性筛选：all、public、private。
     * @param nextUrl 分页 URL，非空时优先请求下一页。
     */
    suspend fun getFollowIllustsResponse(
        restrict: String = "all",
        nextUrl: String? = null,
    ): FollowIllusts = networkCall("获取关注插画失败 restrict=$restrict") {
        val cacheGeneration = illustCache.generation()
        val response: FollowIllusts = apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v2/illust/follow") {
                parameter("restrict", restrict)
            }.body()
        }
        illustCache.putAllIfGeneration(cacheGeneration, response.illusts)
        response
    }

    /**
     * 获取关注用户最新插画列表（兼容旧调用）。
     */
    suspend fun getFollowIllusts(restrict: String = "all"): List<Illust> =
        getFollowIllustsResponse(restrict = restrict).illusts

    /**
     * 获取作品详情。
     */
    suspend fun getIllustDetail(illustId: Long): Illust =
        networkCall("获取作品详情失败 illustId=$illustId") {
            // 响应回填共享 LRU 必须属于发请求时的会话；旧结果仍原样返回调用者。
            val cacheGeneration = illustCache.generation()
            val response: IllustDetailResponse = apiClient.get("/v1/illust/detail") {
                parameter("filter", "for_android")
                parameter("illust_id", illustId)
            }.body()
            illustCache.putIfGeneration(cacheGeneration, response.illust)
            response.illust
        }

    /**
     * 获取动图 (Ugoira) 元数据（含 zip 包地址与各帧延迟时间）。
     */
    suspend fun getUgoiraMetadata(illustId: Long): UgoiraMetadataResponse =
        networkCall("获取动图元数据失败 illustId=$illustId") {
            apiClient.get("/v1/ugoira/metadata") {
                parameter("illust_id", illustId)
            }.body()
        }

    /**
     * 获取作品评论响应（含 nextUrl）。
     */
    suspend fun getIllustCommentsResponse(
        illustId: Long,
        nextUrl: String? = null,
    ): CommentResponse = networkCall("获取作品评论失败 illustId=$illustId") {
        apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v3/illust/comments") {
                parameter("illust_id", illustId)
            }.body()
        }
    }

    /**
     * 发表作品评论或回复指定评论。
     *
     * @param illustId 作品 ID。
     * @param comment 评论内容。
     * @param parentCommentId 被回复的评论 ID；为空时发表普通评论。
     */
    suspend fun postComment(
        illustId: Long,
        comment: String,
        parentCommentId: Long? = null,
    ): Unit = networkCall("发表评论失败 illustId=$illustId") {
        postCommentTo(
            path = "/v1/illust/comment/add",
            idField = "illust_id",
            targetId = illustId,
            comment = comment,
            parentCommentId = parentCommentId,
        )
    }

    /**
     * 获取小说评论响应（含 nextUrl）。响应结构与插画评论同构，复用 [CommentResponse]。
     */
    suspend fun getNovelCommentsResponse(
        novelId: Long,
        nextUrl: String? = null,
    ): CommentResponse = networkCall("获取小说评论失败 novelId=$novelId") {
        apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v3/novel/comments") {
                parameter("novel_id", novelId)
            }.body()
        }
    }

    /**
     * 发表小说评论或回复指定评论。
     *
     * @param novelId 小说 ID。
     * @param comment 评论内容。
     * @param parentCommentId 被回复的评论 ID；为空时发表普通评论。
     */
    suspend fun postNovelComment(
        novelId: Long,
        comment: String,
        parentCommentId: Long? = null,
    ): Unit = networkCall("发表小说评论失败 novelId=$novelId") {
        postCommentTo(
            path = "/v1/novel/comment/add",
            idField = "novel_id",
            targetId = novelId,
            comment = comment,
            parentCommentId = parentCommentId,
        )
    }

    /**
     * 提交评论或回复：作品与小说评论接口只有提交路径与目标 ID 的表单字段名不同，故共用此实现。
     * 失败提示标签由各公开方法自带的 networkCall 承载，此处只负责请求体。
     *
     * @param path 评论提交端点
     * @param idField 目标 ID 的表单字段名（illust_id / novel_id）
     * @param targetId 目标作品或小说 ID
     * @param comment 评论内容
     * @param parentCommentId 被回复的评论 ID；为空时发表普通评论
     */
    private suspend fun postCommentTo(
        path: String,
        idField: String,
        targetId: Long,
        comment: String,
        parentCommentId: Long?,
    ) {
        apiClient.post(path) {
            header("Content-Type", "application/x-www-form-urlencoded")
            setBody(
                FormDataContent(
                    Parameters.build {
                        append(idField, targetId.toString())
                        append("comment", comment)
                        if (parentCommentId != null) {
                            append("parent_comment_id", parentCommentId.toString())
                        }
                    },
                ),
            )
        }
    }

    /**
     * 获取相关作品响应（含 nextUrl）。
     */
    suspend fun getIllustRelatedResponse(
        illustId: Long,
        nextUrl: String? = null,
    ): Recommend = networkCall("获取相关作品失败 illustId=$illustId") {
        val cacheGeneration = illustCache.generation()
        val response: Recommend = apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v2/illust/related") {
                parameter("filter", "for_android")
                parameter("illust_id", illustId)
            }.body()
        }
        illustCache.putAllIfGeneration(cacheGeneration, response.illusts)
        response
    }

    /**
     * 获取相关作品列表（兼容旧调用）。
     */
    suspend fun getIllustRelated(illustId: Long): List<Illust> =
        getIllustRelatedResponse(illustId).illusts

    /**
     * 获取插画系列响应（含 nextUrl 与系列详情）。
     */
    suspend fun getIllustSeriesResponse(
        seriesId: Long,
        nextUrl: String? = null,
    ): IllustSeriesWithIdModel = networkCall("获取系列详情失败 seriesId=$seriesId") {
        val cacheGeneration = illustCache.generation()
        val response: IllustSeriesWithIdModel = apiClient.pagedRequest(nextUrl) {
            apiClient.get("/v1/illust/series") {
                parameter("illust_series_id", seriesId)
            }.body()
        }
        response.illusts?.let { illustCache.putAllIfGeneration(cacheGeneration, it) }
        response
    }

    /**
     * 下载动图 Zip 包字节流（自动应用用户配置的图源镜像 Host）。
     *
     * 整包读入内存，仅保留给小负载与既有测试使用；播放/保存链路应使用
     * [downloadUgoiraZipToFile] 流式落盘（架构审查 中-15）。
     */
    suspend fun downloadUgoiraZip(zipUrl: String): ByteArray =
        networkCall("下载动图 Zip 失败 url=$zipUrl") {
            lazyDownloadClient.get(resolveUgoiraZipUrl(zipUrl)) {
                header("Referer", PixivHosts.PIXIV_APP_API)
            }.body()
        }

    /**
     * 下载动图 Zip 包并流式落盘至 [targetPath]（自动应用用户配置的图源镜像 Host）。
     *
     * 采用 prepareGet + 64KB 缓冲写盘（与 [DownloadRepository.downloadToTempFile] 同一模式），
     * zip 不再整体驻留堆内存（架构审查 中-15）。
     * 大小防护三重校验（上限 [maxUgoiraZipBytes]，默认与 [DownloadRepository.DEFAULT_MAX_DOWNLOAD_BYTES] 对齐）：
     * 写盘前按声明 Content-Length 预检、流中按累计字节上限拦截、结束后核验实收字节与声明长度一致；
     * 下载或写盘失败时清理半成品文件后向上抛出。
     *
     * @return [targetPath] 本身。
     */
    suspend fun downloadUgoiraZipToFile(
        zipUrl: String,
        targetPath: Path,
        onProgress: ((bytesRead: Long, totalBytes: Long?) -> Unit)? = null,
    ): Path =
        networkCall("下载动图 Zip 失败 url=$zipUrl") {
            val verifiedUrl = resolveUgoiraZipUrl(zipUrl)
            try {
                lazyDownloadClient.prepareGet(verifiedUrl) {
                    header("Referer", PixivHosts.PIXIV_APP_API)
                }.execute { response ->
                    StreamingDownload.writeResponseToFile(
                        response = response,
                        targetFile = targetPath,
                        maxBytes = maxUgoiraZipBytes,
                        failureLabel = "下载动图 Zip 失败",
                        onProgress = onProgress,
                    )
                }
            } catch (t: Throwable) {
                withContext(NonCancellable + Dispatchers.IO) {
                    FileSystem.SYSTEM.delete(targetPath, mustExist = false)
                }
                throw t
            }
            targetPath
        }

    /** 解析动图 Zip 的受信任下载地址：先套用用户配置的镜像 Host，再过图片域名白名单。 */
    private fun resolveUgoiraZipUrl(zipUrl: String): String {
        val mirrorHost = settingsRepository.pictureSource
        val mappedUrl = zipUrl.mapToPictureSource(mirrorHost)
        return TrustedUrlPolicy.imageUrl(mappedUrl, mirrorHost)
    }
}

