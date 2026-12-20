package com.perol.pixez.shared.platform

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.perol.pixez.shared.R

/**
 * 下载状态通知的边界；通知属于尽力而为的系统副作用，失败不应改变下载任务终态。
 */
interface DownloadNotificationSink {
    fun notifyProgress(id: Long, title: String, current: Int, total: Int)
    fun notifyFinished(id: Long, title: String, successCount: Int, failedCount: Int)
    fun cancel(id: Long)
}

/**
 * 下载状态与系统通知实现：支持 Android 16 (API 36) Rich Ongoing Notifications 实时动态胶囊下载通知。
 */
class DownloadNotifier : DownloadNotificationSink {
    private val channelId = IMAGE_DOWNLOAD_CHANNEL_ID

    private fun getNotificationManager(context: Context): NotificationManager? {
        return context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    }

    private fun createChannelIfNeeded(context: Context) {
        // 旧渠道清理已上移到 Application.onCreate（migrateLegacyDownloadChannels），
        // 不再在每次进度通知前重复删除。
        ensureDownloadNotificationChannel(
            context = context,
            channelId = channelId,
            importance = NotificationManager.IMPORTANCE_DEFAULT,
            nameRes = R.string.download_channel_name,
            descriptionRes = R.string.download_channel_description,
        )
    }

    override fun notifyProgress(id: Long, title: String, current: Int, total: Int) {
        val context = BrowserLauncherContext.applicationContext ?: return
        createChannelIfNeeded(context)
        val manager = getNotificationManager(context) ?: return

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("pixez://downloads?taskId=$id")).apply {
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            stableNotificationId(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val localized = context.localizedForAppLanguage()
        val progress = normalizeDownloadProgress(current, total, indeterminate = false)
        val progressTitle = localized.getString(R.string.download_progress_title, title)
        val notification = buildDownloadProgressNotification(
            context = context,
            channelId = channelId,
            title = progressTitle,
            current = progress.current,
            total = progress.total,
            contentIntent = pendingIntent,
            includeLiveStatus = true,
            indeterminate = progress.indeterminate,
            liveText = localized.getString(
                R.string.download_live_text,
                progress.current,
                progress.total,
                progress.percent,
            ),
        )
        manager.notify(stableNotificationTag(id), stableNotificationId(id), notification)
    }

    override fun notifyFinished(id: Long, title: String, successCount: Int, failedCount: Int) {
        val context = BrowserLauncherContext.applicationContext ?: return
        createChannelIfNeeded(context)
        val manager = getNotificationManager(context) ?: return

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("pixez://downloads?taskId=$id")).apply {
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            stableNotificationId(id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val localized = context.localizedForAppLanguage()
        val summaryText = if (failedCount == 0) {
            localized.getString(R.string.download_finished_all, successCount)
        } else {
            localized.getString(R.string.download_finished_partial, successCount, failedCount)
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(localized.getString(R.string.download_finished_title, title))
            .setContentText(summaryText)
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(stableNotificationTag(id), stableNotificationId(id), notification)
    }

    override fun cancel(id: Long) {
        val context = BrowserLauncherContext.applicationContext ?: return
        val manager = getNotificationManager(context) ?: return
        manager.cancel(stableNotificationTag(id), stableNotificationId(id))
    }
}
