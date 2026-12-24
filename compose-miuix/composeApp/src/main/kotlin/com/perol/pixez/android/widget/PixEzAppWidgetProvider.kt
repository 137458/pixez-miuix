package com.perol.pixez.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import com.perol.pixez.R
import com.perol.pixez.android.MainActivity
import com.perol.pixez.shared.AppDependencies
import com.perol.pixez.shared.data.repository.WidgetRepository
import com.perol.pixez.shared.network.TrustedUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * PixEz 桌面小部件 Provider。
 *
 * 核心功能：
 * 1. 支持自动从本地数据库缓存或网络按需获取最新插画，彻底解决小部件初始黑屏无内容的问题。
 * 2. 支持独立图源 CDN（如 i.pixiv.re 镜像与官方原站）以及独立的内容推荐类型（日榜/周榜/月榜/推荐/最新/关注等）。
 * 3. 自动缩放位图至安全尺寸，避免 RemoteViews Binder 事务超限崩溃。
 */
class PixEzAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        // AppWidgetProvider 已把 ACTION_APPWIDGET_UPDATE 派发给 onUpdate，
        // 此处只处理自有刷新动作，避免同一次广播触发两轮数据库读取与位图下载。
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, PixEzAppWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(component)
            if (appWidgetIds != null && appWidgetIds.isNotEmpty()) {
                for (id in appWidgetIds) {
                    updateAppWidget(context, appWidgetManager, id)
                }
            }
        }
    }

    private fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val generation = commitCoordinator.begin(appWidgetId)
        refreshScope.launch {
            try {
                val app = requireNotNull(AppDependencies.orNull()) {
                    "AppDependencies 尚未初始化，无法刷新小组件"
                }
                val settings = app.settingsRepository
                val views = widgetRepository.prepareWidgetUpdate { cached ->
                    val illustId = cached?.illust_id ?: 0L
                    val title = cached?.title ?: "PixEz"
                    val author = cached?.user_name ?: "Pixiv"
                    val rawPreviewUrl = cached?.large_url?.ifBlank { cached.picture_url } ?: cached?.picture_url.orEmpty()

                    val views = RemoteViews(context.packageName, R.layout.widget_illust)
                    views.setTextViewText(R.id.widget_title, title)
                    views.setTextViewText(R.id.widget_author, author)

                    // 点击跳转 Intent
                    val intent = Intent(context, MainActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        if (illustId > 0) {
                            data = Uri.parse("pixez://illust/$illustId")
                        }
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val pendingIntent = PendingIntent.getActivity(
                        context,
                        appWidgetId,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                    val bitmap = if (rawPreviewUrl.isNotBlank()) {
                        val effectivePictureSource = settings.widgetPictureSource.ifBlank { settings.pictureSource }
                        val transformedUrl = if (effectivePictureSource.isNotBlank() && effectivePictureSource != "i.pximg.net") {
                            rawPreviewUrl.replace("://i.pximg.net", "://$effectivePictureSource")
                        } else {
                            rawPreviewUrl
                        }
                        downloadBitmapWithFallback(transformedUrl, rawPreviewUrl, effectivePictureSource)
                    } else null
                    // 桌面可能复用上次的布局，缺图时也要清除旧位图。
                    views.setImageViewBitmap(R.id.widget_image, bitmap)
                    views
                } ?: return@launch

                commitCoordinator.commitIfLatest(appWidgetId, generation) {
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PixEzAppWidgetProvider", "Failed to update app widget $appWidgetId", e)
            }
        }
    }

    private fun downloadBitmapWithFallback(
        primaryUrl: String,
        fallbackUrl: String,
        mirrorHost: String,
    ): Bitmap? {
        val primary = downloadBitmap(primaryUrl, mirrorHost)
        if (primary != null) return primary
        return if (primaryUrl != fallbackUrl) downloadBitmap(fallbackUrl, mirrorHost) else null
    }

    /**
     * 下载小组件图片，禁用自动重定向并逐跳校验 host。
     *
     * 图源 host 可来自用户在设置里填写的镜像值，[HttpURLConnection] 的自动重定向会让
     * 该 host 通过 3xx 把请求带到任意站点，因此每一跳都先过 [TrustedUrlPolicy.widgetImageUrl]
     * （内置 pximg 白名单 ∪ 用户镜像 host）再发起下一次请求，跳数上限 [MAX_REDIRECT_HOPS]。
     */
    private fun downloadBitmap(imageUrl: String, mirrorHost: String): Bitmap? {
        var nextUrl = imageUrl
        var hop = 0
        while (true) {
            val trustedUrl = runCatching { TrustedUrlPolicy.widgetImageUrl(nextUrl, mirrorHost) }
                .getOrElse {
                    Log.w("PixEzAppWidgetProvider", "Rejected widget image URL: $nextUrl", it)
                    return null
                }
            val connection = try {
                (URL(trustedUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = WIDGET_HTTP_TIMEOUT_MS
                    readTimeout = WIDGET_HTTP_TIMEOUT_MS
                    setRequestProperty("Referer", "https://app-api.pixiv.net/")
                    setRequestProperty("User-Agent", "PixivAndroidApp/5.0.234")
                    instanceFollowRedirects = false
                }
            } catch (e: Exception) {
                Log.w("PixEzAppWidgetProvider", "Failed to open widget connection: $trustedUrl", e)
                return null
            }
            try {
                val status = runCatching { connection.responseCode }.getOrDefault(HTTP_STATUS_UNAVAILABLE)
                if (status in HTTP_STATUS_REDIRECT_RANGE) {
                    if (hop >= MAX_REDIRECT_HOPS) {
                        Log.w("PixEzAppWidgetProvider", "Widget image redirect limit reached: $trustedUrl")
                        return null
                    }
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank()) return null
                    nextUrl = URL(URL(trustedUrl), location).toString()
                    hop++
                    continue
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    Log.w("PixEzAppWidgetProvider", "Widget image HTTP $status for $trustedUrl")
                    return null
                }
                return connection.inputStream.use { decodeWidgetBitmap(it) }
            } catch (e: Exception) {
                Log.w("PixEzAppWidgetProvider", "Failed to download widget bitmap: $trustedUrl", e)
                return null
            } finally {
                // 释放连接与 keep-alive socket，覆盖重定向续跳与解码失败提前返回路径。
                connection.disconnect()
            }
        }
    }

    /**
     * 解码小组件位图：先读字节、用一遍 inJustDecodeBounds 取尺寸算出 [inSampleSize]，再按降采样解码。
     *
     * 直接整幅解码再 createScaledBitmap 会让 4000×6000 的封面先以约 96 MB 的 ARGB 位图常驻，
     * 而 RemoteViews 只用到 800px；降采样在解码阶段就削减内存，缩放仍保留以落到精确边长。
     */
    private fun decodeWidgetBitmap(input: java.io.InputStream): Bitmap? {
        val bytes = input.readBytes()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
        }
        val originalBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (originalBitmap.width <= WIDGET_IMAGE_MAX_DIMENSION && originalBitmap.height <= WIDGET_IMAGE_MAX_DIMENSION) {
            return originalBitmap
        }
        val scale = WIDGET_IMAGE_MAX_DIMENSION.toFloat() / maxOf(originalBitmap.width, originalBitmap.height)
        val newWidth = (originalBitmap.width * scale).toInt().coerceAtLeast(1)
        val newHeight = (originalBitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(originalBitmap, newWidth, newHeight, true)
        if (scaled != originalBitmap) {
            originalBitmap.recycle()
        }
        return scaled
    }

    /** 取 2 的幂次采样率：降采样后仍不小于 [WIDGET_IMAGE_MAX_DIMENSION]，留给随后的精确缩放收尾。 */
    private fun calculateInSampleSize(width: Int, height: Int): Int {
        var sampleSize = 1
        while (width / (sampleSize * 2) >= WIDGET_IMAGE_MAX_DIMENSION &&
            height / (sampleSize * 2) >= WIDGET_IMAGE_MAX_DIMENSION
        ) {
            sampleSize *= 2
        }
        return sampleSize
    }

    companion object {
        /** 小组件图片下载超时（毫秒），广播刷新需快速返回，不宜用全局默认。 */
        private const val WIDGET_HTTP_TIMEOUT_MS = 10_000

        /** 逐跳 host 校验允许的重定向跳数上限。 */
        private const val MAX_REDIRECT_HOPS = 5

        /** 重定向状态码区间（300-399），禁用自动重定向后手动跟进。 */
        private val HTTP_STATUS_REDIRECT_RANGE = 300..399

        /** 读不到响应码时的哨兵值，避免与合法状态码混淆。 */
        private const val HTTP_STATUS_UNAVAILABLE = -1

        /** 小组件位图边长上限（px），RemoteViews Binder 事务超限会崩溃。 */
        private const val WIDGET_IMAGE_MAX_DIMENSION = 800

        const val ACTION_REFRESH_WIDGET = "com.perol.pixez.action.REFRESH_WIDGET"

        /**
         * 进程级刷新 scope。
         *
         * AppWidgetProvider 每次广播都会新建实例，实例级 CoroutineScope 从不 cancel，
         * 会在每次刷新后留下无用 scope；改为随进程存活的单例 scope。
         */
        private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val commitCoordinator = WidgetCommitCoordinator()

        /**
         * 小部件缓存仓库（进程级常驻）。
         *
         * 设置与数据库驱动复用 [AppDependencies] 的同一份实例，不再自建
         * `SettingsRepository` + `DriverFactory`：多份实例会让主应用内改设置后
         * 小部件的缓存判定滞后，也会增加 SQLITE_BUSY 概率。
         */
        private val widgetRepository: WidgetRepository by lazy {
            val app = requireNotNull(AppDependencies.orNull()) {
                "AppDependencies 尚未初始化，无法构建小组件依赖"
            }
            WidgetRepository(
                driverFactory = app.driverFactory,
                settingsRepository = app.settingsRepository,
                tokenStorage = app.tokenStorage,
            )
        }
    }
}

/**
 * 按小组件 ID 串行化最终提交并按请求代数丢弃过期结果，消除 prepareWidgetUpdate 与 updateAppWidget 间的覆盖窗口。
 */
internal class WidgetCommitCoordinator {
    private val generations = ConcurrentHashMap<Int, AtomicLong>()
    private val commitLocks = ConcurrentHashMap<Int, Mutex>()

    fun begin(appWidgetId: Int): Long =
        generations.computeIfAbsent(appWidgetId) { AtomicLong(0L) }.incrementAndGet()

    suspend fun commitIfLatest(
        appWidgetId: Int,
        generation: Long,
        commit: () -> Unit,
    ): Boolean {
        val lock = commitLocks.computeIfAbsent(appWidgetId) { Mutex() }
        return lock.withLock {
            if (generations[appWidgetId]?.get() != generation) {
                false
            } else {
                commit()
                true
            }
        }
    }
}
