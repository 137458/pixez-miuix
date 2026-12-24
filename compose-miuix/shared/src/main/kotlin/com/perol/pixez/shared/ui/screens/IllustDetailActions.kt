package com.perol.pixez.shared.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.repository.BookmarkRepository
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.repository.IllustRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.HapticType
import com.perol.pixez.shared.platform.performHapticFeedback
import com.perol.pixez.shared.ui.AppConstants.IllustType
import com.perol.pixez.shared.ui.components.DelayedClearEffect
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.saveUgoiraIllust
import com.perol.pixez.shared.ui.components.toLocalizedDownloadError
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 收藏请求的标签数量上限：与上游 addBookmark 的 10 个标签限制一致。 */
internal const val BOOKMARK_TAG_LIMIT = 10

/**
 * 收藏标签多选弹窗的提交串：选中的收藏标签在前，作品标签（[autoTagWhenStar] 为真时）在后，
 * 同名只保留第一次出现，整体截断到前 [BOOKMARK_TAG_LIMIT] 个，以单个空格拼接；空串返回 null。
 *
 * @param selectedBookTags 用户选中的收藏标签，调用方保证按 bookTagList 原顺序给出。
 * @param illustTags 作品自带标签名。
 * @param autoTagWhenStar 是否把作品标签一起提交。
 */
internal fun mergeBookmarkTags(
    selectedBookTags: List<String>,
    illustTags: List<String>,
    autoTagWhenStar: Boolean,
): String? {
    val merged = (selectedBookTags + if (autoTagWhenStar) illustTags else emptyList()).distinct()
    return merged.take(BOOKMARK_TAG_LIMIT).joinToString(" ").ifBlank { null }
}

/**
 * 收藏标签列表为空（不弹窗）时的提交串：保持既有语义，作品标签取前 [BOOKMARK_TAG_LIMIT] 个直接拼接，不去重。
 */
internal fun legacyAutoBookmarkTags(illustTags: List<String>, autoTagWhenStar: Boolean): String? =
    if (autoTagWhenStar) illustTags.take(BOOKMARK_TAG_LIMIT).joinToString(" ").ifBlank { null } else null

/**
 * 作品详情页的三项业务动作（收藏 / 下载当前页 / 下载全部）。
 *
 * MIUIX 与 COUI 两套皮肤共用同一份实现：视觉层只决定按钮形态，
 * 收藏后自动下载/关注、保存后自动收藏等设置链路保持一致。
 */
internal class IllustDetailActions(
    private val onBookmark: () -> Unit,
    private val onDownload: () -> Unit,
    private val onDownloadAll: () -> Unit,
) {
    fun bookmark() = onBookmark()

    fun download() = onDownload()

    fun downloadAll() = onDownloadAll()
}

/**
 * 构建详情页业务动作。入参均为页面级状态与仓储，返回的动作对象每次组合刷新，
 * 调用时读取到的收藏/下载状态始终是最新值。
 */
@Composable
internal fun rememberIllustDetailActions(
    illust: Illust?,
    isBookmarked: Boolean,
    isDownloading: Boolean,
    settings: SettingsRepository?,
    strings: AppStrings,
    coroutineScope: CoroutineScope,
    repository: IllustRepository,
    bookmarkRepository: BookmarkRepository,
    downloadRepository: DownloadRepository,
    onBookmarkedChange: (Boolean) -> Unit,
    onBookmarkLoadingChange: (Boolean) -> Unit,
    onBookmarkErrorChange: (String?) -> Unit,
    onDownloadingChange: (Boolean) -> Unit,
    onToast: (ToastData?) -> Unit,
    // 收藏标签多选弹窗插槽：MIUIX 顶栏区块复用默认值，COUI 详情页传入 COUI 弹窗。
    bookTagSelectDialog: (@Composable (
        tags: List<String>,
        onConfirm: (List<String>) -> Unit,
        onDismiss: () -> Unit,
    ) -> Unit)? = null,
): IllustDetailActions {
    // 收藏标签多选弹窗的候选列表：非 null 表示弹窗打开中，期间忽略新的收藏点击。
    var pendingBookTags by remember { mutableStateOf<List<String>?>(null) }
    // 弹窗打开瞬间的作品：确认时仍提交该作品，避免弹窗期间作品切换导致收藏错位。
    var pendingIllust by remember { mutableStateOf<Illust?>(null) }
    var showBookTagDialog by remember { mutableStateOf(false) }
    DelayedClearEffect(showBookTagDialog, pendingBookTags) {
        pendingBookTags = null
        pendingIllust = null
    }

    val submitBookmark: (Illust, List<String>, Boolean, Boolean?) -> Unit = {
        targetIllust, selectedBookTags, useLegacyAutoTags, wasBookmarkedOverride ->
        coroutineScope.launch {
            try {
                onBookmarkLoadingChange(true)
                onBookmarkErrorChange(null)
                val wasBookmarked = wasBookmarkedOverride ?: isBookmarked
                suspendRunCatchingNonCancel {
                    if (wasBookmarked) {
                        bookmarkRepository.deleteBookmark(targetIllust.id)
                    } else {
                        val autoTagWhenStar = settings?.autoTagWhenStar == true
                        val illustTagNames = targetIllust.tags.map { tag -> tag.name }
                        val submitTags = if (useLegacyAutoTags) {
                            legacyAutoBookmarkTags(illustTagNames, autoTagWhenStar)
                        } else {
                            mergeBookmarkTags(selectedBookTags, illustTagNames, autoTagWhenStar)
                        }
                        bookmarkRepository.addBookmark(
                            illustId = targetIllust.id,
                            isPrivate = settings?.defaultPrivateLike ?: false,
                            tags = submitTags,
                        )
                    }
                }.onSuccess {
                    performHapticFeedback(HapticType.Confirm)
                    onBookmarkedChange(!wasBookmarked)
                    if (!wasBookmarked) {
                        if (settings?.saveAfterStar == true) {
                            coroutineScope.launch {
                                onToast(ToastData("${strings.downloadStatusDownloading}…", ToastType.Normal))
                                val task = downloadRepository.download(targetIllust, pageIndex = 0)
                                onToast(
                                    when (task.status) {
                                        DownloadStatus.Success ->
                                            ToastData(strings.downloadStatusSuccess, ToastType.Success)
                                        DownloadStatus.Failed ->
                                            ToastData(
                                                "${strings.downloadStatusFailed}: ${task.error.toLocalizedDownloadError(strings)}",
                                                ToastType.Error,
                                            )
                                        else -> null
                                    },
                                )
                            }
                        }
                        if (settings?.followAfterStar == true) {
                            coroutineScope.launch {
                                followAfterStarIfNeeded(
                                    userId = targetIllust.user.id,
                                    settings = settings,
                                    bookmarkRepository = bookmarkRepository,
                                ) { error ->
                                    Napier.e("收藏后自动关注失败 userId=${targetIllust.user.id}", error, tag = "IllustDetailActions")
                                    onToast(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                                }
                            }
                        }
                    }
                }.onFailure { e ->
                    performHapticFeedback(HapticType.Reject)
                    onBookmarkErrorChange(PixivApiErrorFormatter.format(e, strings))
                }
            } finally {
                onBookmarkLoadingChange(false)
            }
        }
    }

    val performBookmark: () -> Unit = {
        val targetIllust = illust
        val bookTags = settings?.bookTagList.orEmpty()
        // 弹窗展示期间忽略新的点击，避免重复触发收藏请求；
        // 退场动画延迟清理期间允许重新打开并覆盖待选状态，避免快速二次点击被吞。
        if (targetIllust != null && !showBookTagDialog) {
            if (!isBookmarked && bookTags.isNotEmpty()) {
                // 未收藏且存在收藏标签：先弹多选弹窗，确认后才提交。
                pendingBookTags = bookTags
                pendingIllust = targetIllust
                showBookTagDialog = true
            } else {
                // 已收藏（取消收藏）或收藏标签列表为空（一点即收藏）：行为与现状一致。
                submitBookmark(targetIllust, emptyList(), bookTags.isEmpty(), null)
            }
        }
    }

    val pending = pendingBookTags
    val onConfirmBookTags: (List<String>) -> Unit = { selected ->
        val currentPending = pendingBookTags
        if (showBookTagDialog && currentPending != null) {
            val ordered = currentPending.filter { it in selected }
            val target = pendingIllust
            showBookTagDialog = false
            if (bookTagSelectDialog != null) {
                pendingBookTags = null
                pendingIllust = null
            }
            target?.let { submitBookmark(it, ordered, false, false) }
        }
    }
    val onDismissBookTags: () -> Unit = {
        showBookTagDialog = false
        if (bookTagSelectDialog != null) {
            pendingBookTags = null
            pendingIllust = null
        }
    }

    if (bookTagSelectDialog == null) {
        MiuixBookTagSelectDialog(
            tags = pending.orEmpty(),
            show = showBookTagDialog,
            onConfirm = onConfirmBookTags,
            onDismiss = onDismissBookTags,
        )
    } else if (pending != null && showBookTagDialog) {
        bookTagSelectDialog.invoke(pending, onConfirmBookTags, onDismissBookTags)
    }

    val performDownload: () -> Unit = {
        if (!isDownloading && illust != null) {
            val targetIllust = illust
            coroutineScope.launch {
                try {
                    onDownloadingChange(true)
                    performHapticFeedback(HapticType.GestureStart)
                    onToast(ToastData("${strings.downloadStatusDownloading}…", ToastType.Normal))
                    if (IllustType.isUgoira(targetIllust.type)) {
                        val savedPath = saveUgoiraIllust(
                            illust = targetIllust,
                            illustRepository = repository,
                            downloadRepository = downloadRepository,
                        ).getOrThrow()
                        if (settings?.starAfterSave == true && !isBookmarked) {
                            coroutineScope.launch {
                                starAfterSaveIfNeeded(
                                    illustId = targetIllust.id,
                                    isBookmarked = isBookmarked,
                                    settings = settings,
                                    bookmarkRepository = bookmarkRepository,
                                    onBookmarked = { onBookmarkedChange(true) },
                                    onFailure = { error ->
                                        onToast(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                                    },
                                )
                            }
                        }
                        performHapticFeedback(HapticType.Confirm)
                        onToast(ToastData(strings.downloadStatusSuccess, ToastType.Success))
                    } else {
                        val task = downloadRepository.download(targetIllust, pageIndex = 0)
                        onToast(
                            when (task.status) {
                                DownloadStatus.Success -> {
                                    performHapticFeedback(HapticType.Confirm)
                                    if (settings?.starAfterSave == true && !isBookmarked) {
                                        coroutineScope.launch {
                                            starAfterSaveIfNeeded(
                                                illustId = targetIllust.id,
                                                isBookmarked = isBookmarked,
                                                settings = settings,
                                                bookmarkRepository = bookmarkRepository,
                                                onBookmarked = { onBookmarkedChange(true) },
                                                onFailure = { error ->
                                                    onToast(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                                                },
                                            )
                                        }
                                    }
                                    ToastData(strings.downloadStatusSuccess, ToastType.Success)
                                }
                                DownloadStatus.Failed -> {
                                    performHapticFeedback(HapticType.Reject)
                                    ToastData(
                                        "${strings.downloadStatusFailed}: ${task.error.toLocalizedDownloadError(strings)}",
                                        ToastType.Error,
                                    )
                                }
                                else -> null
                            },
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    performHapticFeedback(HapticType.Reject)
                    onToast(
                        ToastData(
                            PixivApiErrorFormatter.format(e, strings),
                            ToastType.Error,
                        ),
                    )
                } finally {
                    onDownloadingChange(false)
                }
            }
        }
    }

    val performDownloadAll: () -> Unit = {
        if (!isDownloading && illust != null) {
            val targetIllust = illust
            coroutineScope.launch {
                try {
                    onDownloadingChange(true)
                    val tasks = downloadRepository.downloadAllPages(
                        illust = targetIllust,
                        onProgress = { completed, total ->
                            onToast(ToastData("${strings.downloadStatusDownloading} $completed/$total", ToastType.Normal))
                        },
                    )
                    val successCount = tasks.count { it.status == DownloadStatus.Success }
                    val failedCount = tasks.count { it.status == DownloadStatus.Failed }
                    if (successCount > 0 && settings?.starAfterSave == true && !isBookmarked) {
                        coroutineScope.launch {
                            starAfterSaveIfNeeded(
                                illustId = targetIllust.id,
                                isBookmarked = isBookmarked,
                                settings = settings,
                                bookmarkRepository = bookmarkRepository,
                                onBookmarked = { onBookmarkedChange(true) },
                                onFailure = { error ->
                                    onToast(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                                },
                            )
                        }
                    }
                    onToast(
                        when {
                            failedCount == 0 -> ToastData("${strings.downloadStatusSuccess}: $successCount/${tasks.size}", ToastType.Success)
                            successCount == 0 -> ToastData(strings.downloadStatusFailed, ToastType.Error)
                            else -> ToastData("${strings.downloadStatusSuccess}: $successCount, ${strings.downloadStatusFailed} $failedCount", ToastType.Normal)
                        },
                    )
                } finally {
                    onDownloadingChange(false)
                }
            }
        }
    }

    return IllustDetailActions(
        onBookmark = performBookmark,
        onDownload = performDownload,
        onDownloadAll = performDownloadAll,
    )
}

/**
 * 若启用「保存后自动收藏」且当前未收藏，则在保存成功后补写一次收藏。
 */
internal suspend fun starAfterSaveIfNeeded(
    illustId: Long,
    isBookmarked: Boolean,
    settings: SettingsRepository?,
    bookmarkRepository: BookmarkRepository?,
    onBookmarked: () -> Unit = {},
    onFailure: (Throwable) -> Unit = {},
) {
    if (settings?.starAfterSave != true || isBookmarked || bookmarkRepository == null) return
    suspendRunCatchingNonCancel {
        bookmarkRepository.addBookmark(
            illustId = illustId,
            isPrivate = settings.defaultPrivateLike,
        )
    }.onSuccess {
        onBookmarked()
    }.onFailure { error ->
        Napier.e("保存后自动收藏失败 illustId=$illustId", error, tag = "IllustDetailActions")
        onFailure(error)
    }
}

/** 收藏成功后按设置自动关注画师；取消继续传播，失败通过回调交给页面反馈。 */
internal suspend fun followAfterStarIfNeeded(
    userId: Long,
    settings: SettingsRepository?,
    bookmarkRepository: BookmarkRepository?,
    onFailure: (Throwable) -> Unit = {},
) {
    if (settings?.followAfterStar != true || bookmarkRepository == null) return
    // 收藏已经成功；关注失败通过回调向用户报告，取消由 suspendRunCatchingNonCancel 继续传播。
    suspendRunCatchingNonCancel { bookmarkRepository.followUser(userId) }
        .onFailure(onFailure)
}
