package com.perol.pixez.shared.ui.coui.page

import com.perol.pixez.shared.ui.AppConstants
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.Dialog
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.ui.LocalDownloadHistoryRepository
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.coui.component.CouiListImage
import com.perol.pixez.shared.ui.coui.component.CouiActionButton
import com.perol.pixez.shared.ui.coui.component.couiDialogMaterialOrNull
import com.perol.pixez.shared.ui.coui.component.couiDialogPlacement
import com.perol.pixez.shared.ui.coui.component.couiPressFeedback
import com.perol.pixez.shared.ui.coui.component.couiPrimaryActionColors
import com.perol.pixez.shared.ui.coui.core.CouiErrorPlaceholder
import com.perol.pixez.shared.ui.coui.core.CouiLoadingPlaceholder
import com.perol.pixez.shared.ui.coui.core.CouiPlaceholder
import com.perol.pixez.shared.ui.coui.core.CouiSecondaryScaffold
import com.perol.pixez.shared.ui.coui.core.CouiTopBarIconButton
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.illustTransitionBounds
import com.perol.pixez.shared.ui.screens.runDownloadHistoryAction
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import kotlinx.coroutines.launch
import com.perol.pixez.shared.ui.coui.icon.CouiIcons

/**
 * COUI 下载历史页：折叠顶栏 + 已下载任务卡片列表。
 *
 * 数据加载、单条删除与清空全部保持原语义；表现层改由 [CouiSecondaryScaffold] 收敛
 * 顶栏、护栏与底栏留白，三态占位用 core 的统一占位件。护栏交给列表的 contentPadding，
 * 正文因此可以滚进顶栏覆盖区。
 */
@Composable
internal fun CouiDownloadHistoryScreen(
    onBack: () -> Unit,
    onIllustClick: (Long) -> Unit,
) {
    val repository = LocalDownloadHistoryRepository.current
    val strings = LocalStrings.current
    val coroutineScope = rememberCoroutineScope()
    val toastSink = LocalToastSink.current

    var retryCount by rememberSaveable { mutableIntStateOf(0) }
    var refreshToken by rememberSaveable { mutableIntStateOf(0) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }

    val state = produceState<Result<List<DownloadTaskHistory>>?>(
        initialValue = null,
        repository,
        retryCount,
        refreshToken,
    ) {
        value = suspendRunCatchingNonCancel { repository.getAllTasks() }
    }

    CouiSecondaryScaffold(
        title = strings.settingDownloadHistory,
        onBack = onBack,
        actions = {
            CouiTopBarIconButton(
                onClick = { showClearConfirm = true },
                icon = CouiIcons.Delete,
                contentDescription = strings.actionClear,
                enabled = state.value?.getOrNull()?.isNotEmpty() == true,
            )
        },
    ) { padding ->
        val result = state.value
        val tasks = result?.getOrNull().orEmpty()
        when {
            result == null -> CouiLoadingPlaceholder(modifier = Modifier.padding(padding))

            !result.isSuccess -> CouiErrorPlaceholder(
                error = result.exceptionOrNull(),
                onRetry = { retryCount++ },
                modifier = Modifier.padding(padding),
            )

            tasks.isEmpty() -> CouiPlaceholder(
                message = strings.downloadHistoryEmpty,
                modifier = Modifier.padding(padding),
            )

            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    end = 12.dp,
                    bottom = padding.calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                overscrollEffect = rememberCouiOverscrollEffect(),
            ) {
                items(
                    items = tasks,
                    key = { it.id },
                    contentType = { "coui_download_history" },
                ) { task ->
                    CouiDownloadHistoryRow(
                        task = task,
                        onClick = { onIllustClick(task.illustId) },
                        onDelete = {
                            coroutineScope.launch {
                                val deleted = runDownloadHistoryAction(strings.btnDelete, strings, toastSink) {
                                    repository.deleteTask(task.id)
                                }
                                if (deleted) refreshToken++
                            }
                        },
                    )
                }
            }
            }
        }
    }

    val clearing = isProcessing
    Dialog(
        onDismissRequest = { if (!clearing) showClearConfirm = false },
        visible = showClearConfirm,
        material = couiDialogMaterialOrNull(),
        title = strings.actionClear,
        message = strings.downloadHistoryClearConfirm,
        placement = couiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = strings.confirm,
            enabled = !clearing,
            style = CouiDialogActionStyle.Primary,
            colors = couiPrimaryActionColors(danger = true),
            onClick = {
                isProcessing = true
                coroutineScope.launch {
                    try {
                        val cleared = runDownloadHistoryAction(strings.actionClear, strings, toastSink) {
                            repository.clearAll()
                        }
                        if (cleared) {
                            refreshToken++
                            showClearConfirm = false
                        }
                    } finally {
                        isProcessing = false
                    }
                }
            },
        ),
        dismissAction = CouiDialogAction(
            text = strings.cancel,
            onClick = { if (!isProcessing) showClearConfirm = false },
        ),
    )
}

/** 单条下载历史卡：缩略图、标题、画师/页码/文件名与状态，右侧删除按钮。 */
@Composable
private fun CouiDownloadHistoryRow(
    task: DownloadTaskHistory,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    val pressInteraction = remember { MutableInteractionSource() }
    val statusColor = when (task.status) {
        DownloadStatus.Success -> scheme.accent
        DownloadStatus.Failed -> CouiDialogDefaults.colors(CouiTheme.isDark).destructive
        else -> scheme.onSurfaceVariant
    }
    val statusLabel = when (task.status) {
        DownloadStatus.Pending -> strings.downloadStatusPending
        DownloadStatus.Downloading -> strings.downloadStatusDownloading
        DownloadStatus.Success -> strings.downloadStatusSuccess
        DownloadStatus.Failed -> strings.downloadStatusFailed
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .illustTransitionBounds(
                illustId = task.illustId.takeIf { it > 0L },
                cornerRadius = 18.dp,
            )
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.card)
            .couiPressFeedback(pressInteraction)
            .clickable(
                interactionSource = pressInteraction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CouiListImage(
            model = task.medium,
            contentDescription = task.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                kind = CouiTextKind.ItemTitle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${task.userName} · #${task.pageIndex + 1}",
                kind = CouiTextKind.ItemSummary,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = task.fileName,
                kind = CouiTextKind.ItemSummary,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = statusLabel,
            kind = CouiTextKind.ItemSummary,
            color = statusColor,
            maxLines = 1,
        )
        CouiActionButton(
            icon = CouiIcons.Delete,
            contentDescription = strings.btnDelete,
            tint = CouiDialogDefaults.colors(CouiTheme.isDark).destructive,
            onClick = onDelete,
        )
    }
}
