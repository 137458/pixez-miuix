package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.local.LocalDatabases
import com.perol.pixez.shared.data.local.SqlDelightAuthTokenStorage
import com.perol.pixez.shared.data.local.SqlDriverFactory
import com.perol.pixez.shared.data.local.createDriver
import com.perol.pixez.shared.data.local.glanceillustpersist.GlanceIllustPersistDatabase
import com.perol.pixez.shared.data.local.glanceillustpersist.Glanceillustpersist
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.AuthTokenStorage
import com.perol.pixez.shared.network.PixivHttpClient
import com.perol.pixez.shared.platform.languageCodeForNum
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock

/** 小组件缓存有效期（毫秒），超时后视为过期触发重新拉取（默认 24 小时）。 */
private const val CACHE_EXPIRY_MILLIS = 24L * 60 * 60 * 1000

/**
 * 桌面小组件专用的数据加载与持久化仓库。
 *
 * 封装小部件在独立进程/广播接收器中的数据读取、按需网络拉取与持久化缓存。
 */
class WidgetRepository(
    private val driverFactory: SqlDriverFactory,
    private val settingsRepository: SettingsRepository,
    private val tokenStorage: AuthTokenStorage? = null,
    private val remoteFetcher: (suspend (type: String, authStorage: AuthTokenStorage) -> List<Illust>)? = null,
) {
    // 库名/schema/旧库补列一律取自登记表：主名与旧 Flutter 库一致，避免自造库名读不到老数据。
    private val glanceDriver = driverFactory.createDriver(LocalDatabases.glanceIllustPersist)
    private val glanceDatabase = GlanceIllustPersistDatabase(glanceDriver)

    /** 同一缓存类型的刷新互斥；不同类型可独立并发，等待中的调用取消不影响正在刷新的调用。 */
    private val refreshMutexes = HashMap<String, Mutex>()
    private val refreshMutexesLock = Any()

    private fun refreshMutexFor(type: String): Mutex = synchronized(refreshMutexesLock) {
        refreshMutexes.getOrPut(type) { Mutex() }
    }

    internal fun isWidgetRequestCurrent(type: String, accountId: String?): Boolean =
        settingsRepository.widgetIllustType == SettingsRepository.normalizeWidgetIllustType(type) &&
            (!isAccountScopedType(type) || settingsRepository.activeUserId == accountId)

    /** 图片下载在缓存锁外进行。期间切号或修改类型时只重试一次，仍过期则不更新桌面。 */
    suspend fun <T : Any> prepareWidgetUpdate(prepare: (Glanceillustpersist?) -> T): T? {
        repeat(2) {
            val type = settingsRepository.widgetIllustType
            val accountId = settingsRepository.activeUserId
            val cached = getOrFetchWidgetIllust(type)
            if (!isWidgetRequestCurrent(type, accountId)) return@repeat
            if (cached != null && cached.ctype != cacheTypeFor(type, accountId)) return@repeat
            val update = prepare(cached)
            currentCoroutineContext().ensureActive()
            if (isWidgetRequestCurrent(type, accountId)) return update
        }
        return null
    }

    /**
     * 获取或网络拉取指定推荐类型的插画信息。
     *
     * 缓存命中且未过有效期直接返回最新一行（ctime 倒序）；
     * 过期视为未命中，重新拉取并在写入前清理同类型旧行，避免缓存永不刷新与库无限膨胀。
     *
     * 多个小组件或重复广播可能同时请求同一类型：按规范化类型串行并持锁重新检查缓存，
     * 后到者复用刚落盘的新缓存而不重复拉取或回写旧响应。空结果与普通失败不写入缓存；
     * 取消或失败都会释放锁，下一个调用者仍可正常重试。
     */
    suspend fun getOrFetchWidgetIllust(targetType: String): Glanceillustpersist? = withContext(Dispatchers.IO) {
        val type = targetType.ifBlank { "recom" }
        val accountId = settingsRepository.activeUserId
        val cacheType = cacheTypeFor(type, accountId)
        fun accountChanged() = isAccountScopedType(type) && settingsRepository.activeUserId != accountId

        refreshMutexFor(cacheType).withLock {
            val cached = try {
                glanceDatabase.glanceIllustPersistQueries.selectByType(cacheType).executeAsList().firstOrNull()
            } catch (e: CancellationException) {
                // 取消必须中止整个刷新，不能当成缓存未命中继续访问网络。
                throw e
            } catch (e: Exception) {
                // 缓存读失败回退网络拉取，但保留日志便于发现 DB 损坏/权限问题（同文件其余 catch 均有日志）。
                Napier.w("小组件缓存读取失败 type=$type", e)
                null
            }
            if (accountChanged()) return@withLock null
            if (cached != null && !isCacheExpired(cached.ctime)) {
                return@withLock cached
            }

            val fetchedList = fetchFromRemote(type)
            if (accountChanged()) return@withLock null
            if (fetchedList.isNotEmpty()) {
                val now = Clock.System.now().toEpochMilliseconds()
                // 写入失败只记告警、不影响返回内存数据（降级语义与原先 try/catch 一致）；
                // 用 suspendRunCatchingNonCancel 而非常规 runCatching，避免协程取消被吞成"保存失败"。
                val saveResult = suspendRunCatchingNonCancel {
                    glanceDatabase.glanceIllustPersistQueries.transaction {
                        // 先清理同缓存身份旧行再写入，避免每次刷新净增一整页导致库无限膨胀。
                        glanceDatabase.glanceIllustPersistQueries.deleteByType(cacheType)
                        fetchedList.forEach { illust ->
                            val row = illust.toWidgetCacheRow(cacheType, now)
                            glanceDatabase.glanceIllustPersistQueries.insertOrReplace(
                                id = null,
                                illust_id = row.illust_id,
                                user_id = row.user_id,
                                picture_url = row.picture_url,
                                title = row.title,
                                user_name = row.user_name,
                                ctype = row.ctype,
                                original_url = row.original_url,
                                large_url = row.large_url,
                                ctime = row.ctime,
                            )
                        }
                    }
                }
                if (saveResult.isFailure) {
                    saveResult.exceptionOrNull()?.let { error ->
                        Napier.w("Failed to save widget illusts to db: ${error.message}", tag = "WidgetRepository")
                    }
                    return@withLock fetchedList.first().toWidgetCacheRow(cacheType, now)
                }
                val persisted = suspendRunCatchingNonCancel {
                    glanceDatabase.glanceIllustPersistQueries.selectByType(cacheType).executeAsList().firstOrNull()
                }.onFailure { error ->
                    Napier.w("Failed to read back widget illusts: ${error.message}", tag = "WidgetRepository")
                }.getOrNull()
                return@withLock persisted ?: fetchedList.first().toWidgetCacheRow(cacheType, now)
            }
            null
        }?.takeUnless { accountChanged() }
    }

    private fun cacheTypeFor(type: String, accountId: String?): String =
        if (isAccountScopedType(type)) {
            val accountScope = accountId?.let { "account:$it" } ?: "signed-out"
            "${SettingsRepository.WIDGET_ILLUST_TYPE_FOLLOW}|$accountScope"
        } else {
            type
        }

    private fun isAccountScopedType(type: String): Boolean =
        type == SettingsRepository.WIDGET_ILLUST_TYPE_FOLLOW || type == "news" || type == "follow"

    private fun Illust.toWidgetCacheRow(type: String, ctime: Long): Glanceillustpersist =
        Glanceillustpersist(
            id = 0L,
            illust_id = id,
            user_id = user.id,
            picture_url = imageUrls.medium.ifBlank { imageUrls.large },
            title = title,
            user_name = user.name,
            ctype = type,
            original_url = metaSinglePage?.originalImageUrl
                ?: metaPages.firstOrNull()?.imageUrls?.original.orEmpty(),
            large_url = imageUrls.large,
            ctime = ctime,
        )

    /**
     * 判断缓存行是否已超过有效期（[CACHE_EXPIRY_MILLIS]，默认 24 小时）。
     */
    private fun isCacheExpired(ctime: Long): Boolean {
        val now = Clock.System.now().toEpochMilliseconds()
        return now - ctime >= CACHE_EXPIRY_MILLIS
    }

    private suspend fun fetchFromRemote(type: String): List<Illust> {
        val ownedAccountDriver = if (tokenStorage == null) {
            driverFactory.createDriver(LocalDatabases.account)
        } else {
            null
        }
        val resolvedTokenStorage = tokenStorage ?: SqlDelightAuthTokenStorage(
            requireNotNull(ownedAccountDriver),
            // 小组件进程经同一设置桥读取活跃账号指针：follow 流需鉴权，须以当前登录账号身份请求；
            // widget 只读账号库，不注入 setActiveUserId（活跃指针自愈分支自然退化为空操作）。
            getActiveUserId = { settingsRepository.activeUserId },
        )
        val pixivHttpClient = if (remoteFetcher == null) {
            PixivHttpClient(
                tokenStorage = resolvedTokenStorage,
                // 语言码经共享解析函数取自用户设置（架构审查 中-14），小组件请求语言与 App 内一致。
                languageProvider = { languageCodeForNum(settingsRepository.languageNum) },
                // 小组件进程无 AppDependencies 可反查，DoH 模式改由本仓库持有的设置仓库注入（架构审查高-2）。
                modeProvider = { isOauthHost ->
                    if (isOauthHost) settingsRepository.oauthNetworkMode else settingsRepository.apiNetworkMode
                },
            )
        } else {
            null
        }
        return try {
            try {
                remoteFetcher?.invoke(type, resolvedTokenStorage)
                    ?: fetchDefaultRemote(type, requireNotNull(pixivHttpClient))
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Napier.w("Failed to fetch widget illusts for type $type: ${e.message}", tag = "WidgetRepository")
                emptyList()
            }
        } finally {
            pixivHttpClient?.let { runCatching { it.close() } }
            ownedAccountDriver?.let { driver ->
                runCatching { driverFactory.closeDriver(driver) }
            }
        }
    }

    private suspend fun fetchDefaultRemote(type: String, pixivHttpClient: PixivHttpClient): List<Illust> {
        // 复用本次拉取自建的下载 client：其生命周期由 fetchFromRemote 的 finally 关闭，避免另建引擎后无人回收。
        val illustRepo = IllustRepository(
            apiClient = pixivHttpClient.apiClient,
            settingsRepository = settingsRepository,
            downloadClient = pixivHttpClient.downloadClient,
        )
        return when (type) {
            "day", "rank" -> illustRepo.getRanking(mode = "day")
            "week" -> illustRepo.getRanking(mode = "week")
            "month" -> illustRepo.getRanking(mode = "month")
            "day_male" -> illustRepo.getRanking(mode = "day_male")
            "day_female" -> illustRepo.getRanking(mode = "day_female")
            // 「动态」= 关注用户新作：上游存储值为 follow_illust，news / follow 为历史遗留值，一律走同一数据源。
            "follow_illust", "news", "follow" -> illustRepo.getFollowIllusts()
            else -> {
                try {
                    illustRepo.getRecommended(forceRefresh = true)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    illustRepo.getWalkthroughIllusts(forceRefresh = true)
                }
            }
        }
    }

    /**
     * 显式释放小组件数据库驱动与底层资源。
     */
    fun close() {
        runCatching { driverFactory.closeDriver(glanceDriver) }
    }
}
