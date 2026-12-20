package com.perol.pixez.shared.platform

/** 系统通知使用的归一化进度，避免异常计数导致进度条越界或整数溢出。 */
internal data class DownloadProgressSnapshot(
    val current: Int,
    val total: Int,
    val percent: Int,
    val indeterminate: Boolean,
)

internal fun normalizeDownloadProgress(
    current: Int,
    total: Int,
    indeterminate: Boolean,
): DownloadProgressSnapshot {
    val safeTotal = total.coerceAtLeast(0)
    val safeCurrent = if (safeTotal == 0) 0 else current.coerceIn(0, safeTotal)
    val safeIndeterminate = indeterminate || safeTotal == 0
    val percent = if (safeTotal == 0) 0 else {
        (safeCurrent.toLong() * 100L / safeTotal.toLong()).toInt().coerceIn(0, 100)
    }
    return DownloadProgressSnapshot(
        current = safeCurrent,
        total = safeTotal,
        percent = percent,
        indeterminate = safeIndeterminate,
    )
}
