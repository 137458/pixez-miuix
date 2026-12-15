package com.perol.pixez.shared.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.data.repository.DownloadHistoryRepository
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.DownloadRetryInProgressException
import com.perol.pixez.shared.data.repository.HISTORY_QUERY_LIMIT
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.actionFailureToast
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel

@Composable
internal fun rememberDownloadTasks(
    history: DownloadHistoryRepository,
    filter: TaskFilter,
    refreshToken: Int,
    retryCount: Int,
): State<Result<List<DownloadTaskHistory>>?> = key(history, filter) {
    produceState<Result<List<DownloadTaskHistory>>?>(null, refreshToken, retryCount) {
        value = suspendRunCatchingNonCancel { filter.loadTasks(history) }
    }
}

internal suspend fun TaskFilter.loadTasks(history: DownloadHistoryRepository): List<DownloadTaskHistory> = when (this) {
    TaskFilter.All -> history.getAllTasks()
    TaskFilter.Running -> history.getActiveTasks()
    TaskFilter.Completed -> history.getTasksByStatus(DownloadStatus.Success)
    TaskFilter.Failed -> history.getTasksByStatus(DownloadStatus.Failed)
}

internal suspend fun runDownloadHistoryAction(
    action: String,
    strings: AppStrings,
    toastSink: (ToastData) -> Unit,
    operation: suspend () -> Unit,
): Boolean = suspendRunCatchingNonCancel { operation() }
    .onFailure { toastSink(actionFailureToast(action, it, strings)) }
    .isSuccess

internal suspend fun retryFailedDownloads(
    downloadHistoryRepository: DownloadHistoryRepository,
    downloadRepository: DownloadRepository,
    strings: AppStrings,
): ToastData {
    var successCount = 0
    var failureCount = 0
    var maxId = Long.MAX_VALUE
    do {
        val failedTasks = suspendRunCatchingNonCancel {
            downloadHistoryRepository.getTasksByStatus(DownloadStatus.Failed, maxId = maxId)
        }.getOrElse { error ->
            val reason = PixivApiErrorFormatter.format(error, strings)
            return ToastData(strings.downloadTaskRetryFailed.format(reason), ToastType.Error)
        }
        if (failedTasks.isEmpty()) break
        failedTasks.forEach { task ->
            suspendRunCatchingNonCancel { downloadRepository.retry(task) }
                .onSuccess { successCount++ }
                .onFailure { error ->
                    // 查询快照与失败/取消收尾交错时会再次看到仍被活动重试占用的行；既已运行就不是失败。
                    if (error !is DownloadRetryInProgressException) failureCount++
                }
        }
        maxId = failedTasks.last().id - 1
    } while (failedTasks.size.toLong() == HISTORY_QUERY_LIMIT)
    return when {
        successCount == 0 && failureCount == 0 -> ToastData(strings.downloadTaskEmptyFailed, ToastType.Normal)
        failureCount == 0 -> ToastData(strings.downloadTaskRetrySuccess, ToastType.Success)
        successCount == 0 -> ToastData(strings.downloadTaskRetryFailed.format("$failureCount"), ToastType.Error)
        else -> ToastData(
            "${strings.downloadTaskRetrySuccess} ($successCount), " + strings.downloadTaskRetryFailed.format("$failureCount"),
            ToastType.Normal,
        )
    }
}

internal suspend fun clearCompletedDownloads(
    downloadHistoryRepository: DownloadHistoryRepository,
    strings: AppStrings,
): ToastData {
    val cleared = suspendRunCatchingNonCancel {
        downloadHistoryRepository.clearCompleted()
    }.getOrElse { error -> return actionFailureToast(strings.btnDelete, error, strings) }
    return if (cleared) {
        ToastData(strings.downloadTaskClearedCompleted, ToastType.Success)
    } else {
        ToastData(strings.downloadTaskEmptyCompleted, ToastType.Normal)
    }
}
