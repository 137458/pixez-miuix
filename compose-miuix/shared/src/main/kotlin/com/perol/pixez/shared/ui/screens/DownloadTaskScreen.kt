package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.platform.FileLocator
import com.perol.pixez.shared.platform.FileNamePolicy
import com.perol.pixez.shared.platform.getDefaultPictureDirectory
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.MiuixGlassTabRowInContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.ui.LocalDownloadHistoryRepository
import com.perol.pixez.shared.ui.LocalDownloadRepository
import com.perol.pixez.shared.ui.components.EmptyPlaceholder
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.actionFailureToast
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.illustTransitionBounds
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import com.perol.pixez.shared.ui.components.LocalBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 下载任务页：展示全部 / 运行中 / 完成 / 失败四类下载任务，
 * 支持点击跳转作品详情、重试失败任务、删除单条任务、清空已完成任务。
 *
 * 运行中任务列表随下载事件流自动刷新，以跟踪下载状态变化。
 * 为避免筛选切换或事件刷新导致全量重组，任务按当前标签加载一次，再通过 [derivedStateOf] 按筛选条件派生子列表。
 */
@Composable
fun DownloadTaskScreen(
    onBack: () -> Unit,
    onIllustClick: (Long) -> Unit,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val downloadRepository = LocalDownloadRepository.current
    val downloadHistoryRepository = LocalDownloadHistoryRepository.current
    val strings = LocalStrings.current
    // 当前选中的筛选标签，使用 enum + Saver 保证类型安全与进程恢复。
    var selectedFilter by rememberSaveable(stateSaver = TaskFilterSaver) { mutableStateOf(TaskFilter.All) }
    // 用于触发列表重新加载的令牌；删除/重试/清空后自增。
    var refreshToken by rememberSaveable { mutableIntStateOf(0) }
    // 初始加载失败时自增，触发 produceState 重新加载。
    var retryCount by rememberSaveable { mutableIntStateOf(0) }
    // 是否显示批量操作底部菜单。
    var showBatchMenu by rememberSaveable { mutableStateOf(false) }
    // 是否显示清空已完成确认栏。
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    // Toast 提示；ToastData 不是 Saveable 支持的原生类型，故用 remember 而非 rememberSaveable。
    val toastSink = LocalToastSink.current
    // 正在处理中的任务 ID 集合，用于禁用单条操作按钮防止重复提交。
    // 使用 remember 而非 rememberSaveable：进程恢复后协程不会恢复，避免标志位永久锁定。
    var processingTaskIds by remember { mutableStateOf(setOf<Long>()) }
    // 是否正在执行批量操作，用于禁用顶部菜单按钮。
    var isBatchProcessing by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()

    // 按当前标签加载任务（运行中标签仅查运行中/待处理任务）；刷新由下载仓库的任务事件流触发。
    val state = produceState<Result<List<DownloadTaskHistory>>?>(
        initialValue = null,
        downloadHistoryRepository,
        selectedFilter,
        refreshToken,
        retryCount,
    ) {
        // 在 IO 线程执行数据库查询，避免主线程被 SQLite 阻塞。
        // 运行中 Tab 仅查运行中/待处理任务，缩小查询面（对应 TaskFilter.Running.matches）。
        value = suspendRunCatchingNonCancel {
            withContext(Dispatchers.Default) {
                if (selectedFilter == TaskFilter.Running) {
                    downloadHistoryRepository.getTasksByStatus(DownloadStatus.Downloading) +
                        downloadHistoryRepository.getTasksByStatus(DownloadStatus.Pending)
                } else {
                    downloadHistoryRepository.getAllTasks()
                }
            }
        }
    }

    // 通过 derivedStateOf 派生筛选后的列表：只有当底层数据或筛选条件真正改变时才会触发重组，
    // 避免运行中轮询每秒导致全量列表重组。
    val filteredTasks by remember(selectedFilter) { derivedStateOf { state.value?.getOrNull()?.filter(selectedFilter::matches) } }

    // P-5：收集下载仓库的任务状态变更事件驱动刷新，替代秒级全表轮询。
    LaunchedEffect(downloadRepository) {
        // conflate：多页并发下载事件密集，合并为至多一次刷新，避免事件风暴反复全表重查
        downloadRepository.taskEventFlow.conflate().collect { refreshToken++ }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingDownloadTask,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        actions = {
            top.yukonga.miuix.kmp.basic.TooltipBox(text = strings.menuMoreActions) {
                IconButton(
                    onClick = { showBatchMenu = true },
                    enabled = !isBatchProcessing,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                        contentDescription = strings.menuMoreActions,
                    )
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .padding(top = paddingValues.calculateTopPadding()),
            ) {
                // 顶部筛选标签：全部 / 运行中 / 完成 / 失败。
                val filterTabs = remember(strings) {
                    TaskFilter.entries.map { it.label(strings) }
                }
                MiuixGlassTabRowInContent(
                    tabs = filterTabs,
                    selectedTabIndex = selectedFilter.ordinal,
                    onTabSelected = { index ->
                        selectedFilter = TaskFilter.entries.getOrElse(index) { TaskFilter.All }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .transitionTopBarOccluder(),
                )

                when (val result = state.value) {
                    null -> LoadingPlaceholder(modifier = Modifier.weight(1f))
                    else -> when {
                        result.isSuccess -> {
                            val tasks = filteredTasks.orEmpty()
                            if (tasks.isEmpty()) {
                                EmptyPlaceholder(
                                    message = selectedFilter.emptyMessage(),
                                    modifier = Modifier.weight(1f),
                                    icon = MiuixIcons.Symbol.Download,
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
                                    contentPadding = PaddingValues(bottom = 16.dp),
                                ) {
                                    items(
                                        items = tasks,
                                        key = { it.id },
                                        contentType = { "download_task_item" },
                                    ) { task ->
                                        DownloadTaskItem(
                                            task = task,
                                            isProcessing = processingTaskIds.contains(task.id) || isBatchProcessing,
                                            onClick = { onIllustClick(task.illustId) },
                                            onRetry = {
                                                // 在启动协程前设置标志位，降低快速双击导致重复提交的竞态风险。
                                                if (processingTaskIds.contains(task.id)) return@DownloadTaskItem
                                                processingTaskIds = processingTaskIds + task.id
                                                coroutineScope.launch {
                                                    try {
                                                        suspendRunCatchingNonCancel {
                                                            downloadRepository.retry(task)
                                                        }.onSuccess {
                                                            toastSink(ToastData(strings.downloadTaskRetrySuccess, ToastType.Success))
                                                            refreshToken++
                                                        }.onFailure {
                                                            toastSink(
                                                                ToastData(
                                                                    strings.downloadTaskRetryFailed.format(PixivApiErrorFormatter.format(it, strings)),
                                                                    ToastType.Error,
                                                                ),
                                                            )
                                                        }
                                                    } finally {
                                                        processingTaskIds = processingTaskIds - task.id
                                                    }
                                                }
                                            },
                                            onDelete = {
                                                if (processingTaskIds.contains(task.id)) return@DownloadTaskItem
                                                processingTaskIds = processingTaskIds + task.id
                                                coroutineScope.launch {
                                                    try {
                                                        // 删除单条记录时显式切到后台，保持与仓库方法一致的线程语义。
                                                        suspendRunCatchingNonCancel {
                                                            withContext(Dispatchers.Default) {
                                                                downloadHistoryRepository.deleteTask(task.id)
                                                            }
                                                        }.onSuccess {
                                                            refreshToken++
                                                        }.onFailure {
                                                            toastSink(actionFailureToast(strings.btnDelete, it, strings))
                                                        }
                                                    } finally {
                                                        processingTaskIds = processingTaskIds - task.id
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        else -> ErrorPlaceholder(
                            error = result.exceptionOrNull(),
                            onRetry = { retryCount++ },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 批量操作底部菜单：重试失败任务、清空已完成任务。
            if (showBatchMenu) {
                BatchActionMenu(
                    onDismissRequest = { showBatchMenu = false },
                    onRetryFailed = {
                        showBatchMenu = false
                        if (isBatchProcessing) return@BatchActionMenu
                        isBatchProcessing = true
                        coroutineScope.launch {
                            try {
                                // 在后台线程查询所有失败任务；没有失败任务时给出明确提示，避免误导性成功文案。
                                val failedTasks = suspendRunCatchingNonCancel {
                                    withContext(Dispatchers.Default) {
                                        downloadHistoryRepository.getTasksByStatus(DownloadStatus.Failed)
                                    }
                                }.getOrDefault(emptyList())
                                if (failedTasks.isEmpty()) {
                                    toastSink(ToastData(strings.downloadTaskEmptyFailed, ToastType.Normal))
                                    return@launch
                                }

                                // 逐个重试；单个失败不影响其他任务。
                                var successCount = 0
                                var failureCount = 0
                                failedTasks.forEach { task ->
                                    suspendRunCatchingNonCancel { downloadRepository.retry(task) }
                                        .onSuccess { successCount++ }
                                        .onFailure { failureCount++ }
                                }
                                toastSink(
                                    when {
                                        failureCount == 0 ->
                                            ToastData(strings.downloadTaskRetrySuccess, ToastType.Success)

                                        successCount == 0 ->
                                            ToastData(strings.downloadTaskRetryFailed.format("$failureCount"), ToastType.Error)

                                        else ->
                                            ToastData("${strings.downloadTaskRetrySuccess} ($successCount), ${strings.downloadTaskRetryFailed.format("$failureCount")}", ToastType.Normal)
                                    },
                                )
                                refreshToken++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toastSink(ToastData(strings.downloadTaskRetryFailed.format(PixivApiErrorFormatter.format(e, strings)), ToastType.Error))
                            } finally {
                                isBatchProcessing = false
                            }
                        }
                    },
                    onClearCompleted = {
                        showBatchMenu = false
                        showClearConfirm = true
                    },
                    enabled = !isBatchProcessing,
                )
            }

            // 清空已完成确认栏。
            if (showClearConfirm) {
                ClearConfirmBar(
                    onConfirm = {
                        showClearConfirm = false
                        if (isBatchProcessing) return@ClearConfirmBar
                        isBatchProcessing = true
                        coroutineScope.launch {
                            try {
                                // 在后台线程查询所有已完成任务；没有已完成任务时给出明确提示，避免误导性成功文案。
                                val completedTasks = suspendRunCatchingNonCancel {
                                    withContext(Dispatchers.Default) {
                                        downloadHistoryRepository.getTasksByStatus(DownloadStatus.Success)
                                    }
                                }.getOrDefault(emptyList())
                                if (completedTasks.isEmpty()) {
                                    toastSink(ToastData(strings.downloadTaskEmptyCompleted, ToastType.Normal))
                                    return@launch
                                }

                                // 数据库暂无按状态删除接口，逐条在后台线程删除。
                                completedTasks.forEach { task ->
                                    suspendRunCatchingNonCancel {
                                        withContext(Dispatchers.Default) {
                                            downloadHistoryRepository.deleteTask(task.id)
                                        }
                                    }
                                }
                                toastSink(ToastData(strings.downloadTaskClearedCompleted, ToastType.Success))
                                refreshToken++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toastSink(actionFailureToast(strings.btnDelete, e, strings))
                            } finally {
                                isBatchProcessing = false
                            }
                        }
                    },
                    onCancel = { showClearConfirm = false },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/**
 * 下载任务筛选条件，替代 Int 常量以提升类型安全。
 */
internal enum class TaskFilter {
    All,
    Running,
    Completed,
    Failed,
}

internal fun TaskFilter.label(strings: com.perol.pixez.shared.ui.i18n.AppStrings): String = when (this) {
    TaskFilter.All -> strings.downloadTaskFilterAll
    TaskFilter.Running -> strings.downloadTaskFilterRunning
    TaskFilter.Completed -> strings.downloadTaskFilterCompleted
    TaskFilter.Failed -> strings.downloadTaskFilterFailed
}

/**
 * 用于 [rememberSaveable] 保存/恢复 [TaskFilter] 的 [Saver]。
 */
internal val TaskFilterSaver: Saver<TaskFilter, String> = Saver(
    save = { it.name },
    restore = { name -> TaskFilter.entries.find { it.name == name } ?: TaskFilter.All },
)

/**
 * 根据当前筛选条件返回空态提示文案（exhaustive when）。
 */
@Composable
internal fun TaskFilter.emptyMessage(): String {
    val strings = LocalStrings.current
    return when (this) {
        TaskFilter.All -> strings.downloadTaskEmptyAll
        TaskFilter.Running -> strings.downloadTaskEmptyRunning
        TaskFilter.Completed -> strings.downloadTaskEmptyCompleted
        TaskFilter.Failed -> strings.downloadTaskEmptyFailed
    }
}

/**
 * 判断一条历史记录是否匹配当前筛选条件（exhaustive when）。
 *
 * 「运行中」同时包含正在下载与等待中的任务，避免 Pending 任务在分类视图中不可见。
 */
internal fun TaskFilter.matches(task: DownloadTaskHistory): Boolean = when (this) {
    TaskFilter.All -> true
    TaskFilter.Running -> task.status == DownloadStatus.Downloading || task.status == DownloadStatus.Pending
    TaskFilter.Completed -> task.status == DownloadStatus.Success
    TaskFilter.Failed -> task.status == DownloadStatus.Failed
}

/**
 * 单条下载任务列表项：缩略图、标题、画师、状态图标、操作按钮，
 * 运行中任务底部显示进度条。
 */
@Composable
private fun DownloadTaskItem(
    task: DownloadTaskHistory,
    isProcessing: Boolean,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val settingsRepository = com.perol.pixez.shared.ui.LocalSettingsRepository.current
    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .illustTransitionBounds(
                    illustId = task.illustId.takeIf { it > 0L },
                    cornerRadius = 12.dp,
                )
                .clickable(onClick = onClick, enabled = !isProcessing)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PixivAsyncImage(
                model = task.medium,
                contentDescription = task.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = task.title,
                    style = MiuixTheme.textStyles.body1,
                )
                Text(
                    text = "${task.userName} · #${task.pageIndex + 1}",
                    style = MiuixTheme.textStyles.footnote2,
                )
            }
            StatusIcon(
                status = task.status,
                modifier = Modifier.size(20.dp),
            )
            if (task.status == DownloadStatus.Success) {
                IconButton(
                    onClick = {
                        val settings = settingsRepository
                        val storePath = settings.storePath
                        val basePath = storePath?.takeIf { it.isNotBlank() }
                            ?: getDefaultPictureDirectory()
                        val subDir = if (settings.singleFolder == false && task.userName.isNotBlank() && task.userId > 0) {
                            "${FileNamePolicy.sanitizeSegment(task.userName)}_${task.userId}"
                        } else null
                        val fullDir = if (subDir != null) "$basePath/$subDir" else basePath
                        val filePath = "$fullDir/${task.fileName}"
                        FileLocator().showInFileManager(filePath)
                    },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Show),
                        contentDescription = strings.downloadTaskShowInFolder,
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(
                onClick = onRetry,
                enabled = task.status == DownloadStatus.Failed && !isProcessing,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = strings.retry,
                    tint = MiuixTheme.colorScheme.primary,
                )
            }
            IconButton(
                onClick = onDelete,
                enabled = !isProcessing,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                    contentDescription = strings.btnDelete,
                    tint = MiuixTheme.colorScheme.error,
                )
            }
        }

        // 运行中任务展示进度条；当前下载器未暴露字节级进度，使用不确定进度条表示正在进行。
        if (task.status == DownloadStatus.Downloading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
            )
        }
    }
}

/**
 * 状态图标映射：成功/失败/运行中/等待中。
 */
@Composable
private fun StatusIcon(
    status: DownloadStatus,
    modifier: Modifier = Modifier,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    when (status) {
        DownloadStatus.Success -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok), // 完成：用 Ok 语义最接近
            contentDescription = strings.downloadStatusSuccess,
            modifier = modifier,
            tint = MiuixTheme.colorScheme.primary,
        )

        DownloadStatus.Failed -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Report), // 错误：用 Report 语义最接近
            contentDescription = strings.downloadStatusFailed,
            modifier = modifier,
            tint = MiuixTheme.colorScheme.error,
        )

        DownloadStatus.Downloading -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Download),
            contentDescription = strings.downloadStatusDownloading,
            modifier = modifier,
            tint = MiuixTheme.colorScheme.primary,
        )

        DownloadStatus.Pending -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Stopwatch), // 等待中：用 Stopwatch 语义最接近
            contentDescription = strings.downloadStatusPending,
            modifier = modifier,
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 批量操作底部菜单：提供重试失败任务与清空已完成任务入口。
 */
@Composable
private fun BatchActionMenu(
    onDismissRequest: () -> Unit,
    onRetryFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    enabled: Boolean = true,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current

    GlassBottomSheet(
        show = true,
        onDismissRequest = onDismissRequest,
        // 页面采样源（BlurTopBarScaffold 提供）覆盖页面与顶栏且不含抽屉宿主本身。
        backdrop = LocalBackdrop.current,
        title = strings.batchActions,
        // 抽屉由最近一层页面 Scaffold 承载：页面 Scaffold 不保证是全局最外层。
        renderInRootScaffold = false,
    ) {
        Column {
            BasicComponent(
                title = strings.retryFailedTasks,
                onClick = { if (enabled) onRetryFailed() },
            )
            BasicComponent(
                title = strings.clearCompletedTasks,
                onClick = { if (enabled) onClearCompleted() },
            )
        }
    }
}

/**
 * 底部清空确认栏：询问用户是否确认删除全部已完成任务。
 */
@Composable
private fun ClearConfirmBar(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = strings.downloadTaskClearCompletedConfirm,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body1,
        )
        top.yukonga.miuix.kmp.basic.TextButton(
            text = strings.cancel,
            onClick = onCancel,
        )
        top.yukonga.miuix.kmp.basic.Button(
            onClick = onConfirm,
        ) {
            Text(strings.confirm)
        }
    }
}
