package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import io.github.aakira.napier.Napier
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.LocalBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.platform.rememberDirectoryPicker
import com.perol.pixez.shared.platform.rememberSafTreePicker
import com.perol.pixez.shared.platform.SafTreeUriDisplay
import com.perol.pixez.shared.platform.SaveMode
import com.perol.pixez.shared.platform.SettingsSafTreeUriStore
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import top.yukonga.miuix.kmp.basic.BreadcrumbBar
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.utils.insertTextAtSelection
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior

/**
 * 下载设置页：管理保存路径、在文件夹中定位、保存格式、同时下载任务数、
 * 单文件夹模式、Sanity 文件夹与收藏保存联动开关。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun DownloadSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    val strings = LocalStrings.current
    val toastSink = LocalToastSink.current

    // 页面状态：从 SettingsRepository 读取当前各项下载设置。
    var storePath by remember { mutableStateOf(settingsRepository.storePath.orEmpty()) }
    val effectiveStorePath = remember(storePath) {
        storePath.ifBlank { com.perol.pixez.shared.platform.getDefaultPictureDirectory() }
    }
    var format by remember { mutableStateOf(settingsRepository.format) }
    var singleFolder by remember { mutableStateOf(settingsRepository.singleFolder) }
    var overSanityLevelFolder by remember { mutableStateOf(settingsRepository.overSanityLevelFolder) }
    // 保存方式：0 = MediaStore 系统相册，1 = SAF 自选目录（历史值 2 归一为 0）。
    var saveModeIndex by remember { mutableIntStateOf(SaveMode.fromStorageValue(settingsRepository.saveMode).ordinal) }
    val saveModeOptions = listOf(strings.downloadSaveModeMedia, strings.downloadSaveModeSaf)
    // SAF 目录授权状态与保存流程共用 `saf_tree_uri` 键。
    val safTreeUriStore = remember(settingsRepository) { SettingsSafTreeUriStore(settingsRepository) }
    var safTreeUri by remember { mutableStateOf(safTreeUriStore.readTreeUri().orEmpty()) }
    val safTreeSummary = SafTreeUriDisplay.label(safTreeUri).takeIf { it.isNotBlank() }
    // 并发档位与夹取边界由 DownloadRepository 单点派生（架构审查 R5）：设置页不再自建 1..6 字面列表。
    var maxRunningTask by remember { mutableIntStateOf(DownloadRepository.coerceParallelTasks(settingsRepository.maxRunningTask)) }
    val taskCountOptions = remember { DownloadRepository.PARALLEL_TASK_OPTIONS.map(Int::toString) }

    // 对话框显隐状态。
    var showFormatDialog by rememberSaveable { mutableStateOf(false) }

    // 保存格式输入框状态，使用 TextFieldState 跟踪光标/选区以对齐 0.9.5 state-based API。
    val formatState = rememberTextFieldState(initialText = format)
    LaunchedEffect(showFormatDialog) {
        if (showFormatDialog) {
            formatState.edit {
                replace(0, length, format)
                selection = TextRange(format.length)
            }
        }
    }

    // 收藏与保存联动开关
    var defaultPrivateLike by remember { mutableStateOf(settingsRepository.defaultPrivateLike) }
    var autoTagWhenStar by remember { mutableStateOf(settingsRepository.autoTagWhenStar) }
    var followAfterStar by remember { mutableStateOf(settingsRepository.followAfterStar) }
    var saveAfterStar by remember { mutableStateOf(settingsRepository.saveAfterStar) }
    var starAfterSave by remember { mutableStateOf(settingsRepository.starAfterSave) }

    // 初始目录与标题由调用方注入（DN15：platform 层不读 ui 的 CompositionLocal / LocalStrings）。
    val pickDirectory = rememberDirectoryPicker(
        initialDirectory = storePath,
        dialogTitle = strings.dialogSavePath,
    ) { pickedPath ->
        if (!pickedPath.isNullOrBlank()) {
            storePath = pickedPath
            settingsRepository.storePath = pickedPath
        }
    }

    // SAF 目录选择：选中后立即持久化读写授权，供保存流程直接复用。
    val pickSafTree = rememberSafTreePicker { pickedTreeUri ->
        if (!pickedTreeUri.isNullOrBlank()) {
            safTreeUri = pickedTreeUri
            safTreeUriStore.writeTreeUri(pickedTreeUri)
        }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingDownload,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                contentPadding = paddingValues,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
            ) {
                item {
                    SmallTitle(text = strings.downloadSectionSavePath)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(
                            title = strings.dialogSavePath,
                            summary = effectiveStorePath,
                            onClick = { pickDirectory() },
                        )
                        // 只对绝对文件路径拆面包屑：SAF 非 primary:/raw: 分支返回完整 content:// URI，
                        // 按 / 拆分会写出 content: 之类非法路径。
                        if (effectiveStorePath.startsWith("/") && !effectiveStorePath.contains("://")) {
                            val breadcrumbs = remember(effectiveStorePath) {
                                val isWindows = effectiveStorePath.contains('\\') || (effectiveStorePath.length >= 2 && effectiveStorePath[1] == ':')
                                val separator = if (isWindows) "\\" else "/"
                                val rawSegments = effectiveStorePath.split('/', '\\').filter { it.isNotBlank() }
                                val items = mutableListOf<BreadcrumbItem>()
                                var currentAcc = if (!isWindows && effectiveStorePath.startsWith("/")) "/" else ""
                                rawSegments.forEach { seg ->
                                    currentAcc = if (currentAcc.isEmpty() || currentAcc == "/" || currentAcc.endsWith("\\")) {
                                        currentAcc + seg
                                    } else {
                                        currentAcc + separator + seg
                                    }
                                    items.add(BreadcrumbItem(text = seg, path = currentAcc))
                                }
                                items
                            }
                            if (breadcrumbs.isNotEmpty()) {
                                BreadcrumbBar(
                                    items = breadcrumbs,
                                    onItemClick = { index ->
                                        val clickedItem = breadcrumbs.getOrNull(index) ?: return@BreadcrumbBar
                                        if (clickedItem.path.isNotBlank() && clickedItem.path != effectiveStorePath) {
                                            storePath = clickedItem.path
                                            settingsRepository.storePath = clickedItem.path
                                        } else {
                                            pickDirectory()
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }
                        GlassDropdownPreference(
                            backdrop = LocalBackdrop.current,
                            title = strings.dialogSaveMode,
                            items = saveModeOptions,
                            selectedIndex = saveModeIndex,
                            onSelectedIndexChange = { index ->
                                val mode = index.coerceIn(
                                    SaveMode.STORAGE_MEDIA_STORE,
                                    SaveMode.STORAGE_SAF,
                                )
                                saveModeIndex = mode
                                settingsRepository.saveMode = mode
                            },
                        )
                        if (saveModeIndex == SaveMode.STORAGE_SAF) {
                            ArrowPreference(
                                title = strings.dialogSavePath,
                                summary = safTreeSummary,
                                onClick = { pickSafTree() },
                            )
                        }
                        ArrowPreference(
                            title = strings.downloadTaskShowInFolder,
                            summary = null,
                            onClick = {
                                val opened = runCatching {
                                    com.perol.pixez.shared.platform.FileLocator().showInFileManager(effectiveStorePath)
                                }.onFailure {
                                    Napier.e("打开所在文件夹失败 storePath=$effectiveStorePath", it)
                                }.getOrDefault(false)
                                val openedAfterCreate = opened || runCatching {
                                    okio.FileSystem.SYSTEM.createDirectories(
                                        with(okio.Path) { effectiveStorePath.toPath() },
                                    )
                                    com.perol.pixez.shared.platform.FileLocator().showInFileManager(effectiveStorePath)
                                }.onFailure {
                                    Napier.e("创建目录后打开所在文件夹失败 storePath=$effectiveStorePath", it)
                                }.getOrDefault(false)
                                if (!openedAfterCreate) {
                                    toastSink(
                                        ToastData(
                                            strings.openFolderFailed,
                                            ToastType.Error,
                                        )
                                    )
                                }
                            },
                        )
                        SwitchPreference(
                            title = strings.downloadSingleFolder,
                            summary = strings.downloadSingleFolderSummary,
                            checked = singleFolder,
                            onCheckedChange = { checked ->
                                singleFolder = checked
                                settingsRepository.singleFolder = checked
                            },
                        )
                        SwitchPreference(
                            title = strings.downloadSanityFolder,
                            summary = strings.downloadSanityFolderSummary,
                            checked = overSanityLevelFolder,
                            onCheckedChange = { checked ->
                                overSanityLevelFolder = checked
                                settingsRepository.overSanityLevelFolder = checked
                            },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.downloadSectionSaveFormat)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(
                            title = strings.dialogSaveFormat,
                            summary = format,
                            onClick = { showFormatDialog = true },
                        )
                        GlassDropdownPreference(
                            backdrop = LocalBackdrop.current,
                            title = strings.dialogTaskCount,
                            items = taskCountOptions,
                            selectedIndex = (maxRunningTask - 1).coerceIn(0, taskCountOptions.lastIndex),
                            onSelectedIndexChange = { idx ->
                                val count = idx + 1
                                maxRunningTask = count
                                settingsRepository.maxRunningTask = count
                            },
                        )
                    }
                }

                item {
                    FileNameEvalSettingSection()
                }

                item {
                    SmallTitle(text = strings.downloadSectionBookmarkActions)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        SwitchPreference(
                            title = strings.defaultPrivateLike,
                            summary = if (defaultPrivateLike) strings.defaultPrivateLikeSummaryOn else strings.defaultPrivateLikeSummaryOff,
                            checked = defaultPrivateLike,
                            onCheckedChange = { checked ->
                                defaultPrivateLike = checked
                                settingsRepository.defaultPrivateLike = checked
                            },
                        )
                        SwitchPreference(
                            title = strings.autoTagWhenStar,
                            summary = if (autoTagWhenStar) strings.autoTagWhenStarSummaryOn else strings.autoTagWhenStarSummaryOff,
                            checked = autoTagWhenStar,
                            onCheckedChange = { checked ->
                                autoTagWhenStar = checked
                                settingsRepository.autoTagWhenStar = checked
                            },
                        )
                        SwitchPreference(
                            title = strings.feedSettingFollowAfterStar,
                            summary = if (followAfterStar) strings.feedSettingFollowAfterStarSummaryOn else strings.feedSettingFollowAfterStarSummaryOff,
                            checked = followAfterStar,
                            onCheckedChange = { checked ->
                                followAfterStar = checked
                                settingsRepository.followAfterStar = checked
                            },
                        )
                        SwitchPreference(
                            title = strings.saveAfterStar,
                            summary = if (saveAfterStar) strings.saveAfterStarSummaryOn else strings.saveAfterStarSummaryOff,
                            checked = saveAfterStar,
                            onCheckedChange = { checked ->
                                saveAfterStar = checked
                                settingsRepository.saveAfterStar = checked
                            },
                        )
                        SwitchPreference(
                            title = strings.starAfterSave,
                            summary = if (starAfterSave) strings.starAfterSaveSummaryOn else strings.starAfterSaveSummaryOff,
                            checked = starAfterSave,
                            onCheckedChange = { checked ->
                                starAfterSave = checked
                                settingsRepository.starAfterSave = checked
                            },
                        )
                    }
                }
            }
        }

        val formatPlaceholderChips = listOf(
            FormatPlaceholderChip(label = strings.copyTextChipIllustId, text = "{illust_id}"),
            FormatPlaceholderChip(label = strings.copyTextChipPart, text = "{part}"),
            FormatPlaceholderChip(label = strings.copyTextChipTitle, text = "{title}"),
            FormatPlaceholderChip(label = strings.copyTextChipUserId, text = "{user_id}"),
            FormatPlaceholderChip(label = strings.copyTextChipUserName, text = "{user_name}"),
        )

        // 保存格式编辑对话框，支持变量占位符快捷插入。
        GlassDialog(
            show = showFormatDialog,
            onDismissRequest = { showFormatDialog = false },
            backdrop = LocalBackdrop.current,
            title = strings.dialogSaveFormat,
        ) {
            GlassTextField(
                state = formatState,
                label = strings.dialogSaveFormat,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                formatPlaceholderChips.forEach { chip ->
                    FormatInsertChip(
                        label = chip.label,
                        onClick = {
                            formatState.edit {
                                val start = selection.min
                                val end = selection.max
                                replace(start, end, chip.text)
                                val cursor = start + chip.text.length
                                selection = TextRange(cursor)
                            }
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            GlassDialogDualButtons(
                secondaryText = strings.cancel,
                onSecondaryClick = { showFormatDialog = false },
                primaryText = strings.confirm,
                onPrimaryClick = {
                    val trimmed = formatState.text.toString().trim()
                    format = trimmed
                    settingsRepository.format = trimmed
                    showFormatDialog = false
                },
            )
        }
    }
}

/**
 * 占位符 chip 数据：展示文案与插入文本。
 */
private data class FormatPlaceholderChip(
    val label: String,
    val text: String,
)

/**
 * 占位符 chip：点击后在文本框当前光标/选区处插入对应文本。
 */
@Composable
private fun FormatInsertChip(
    label: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(),
        minHeight = 32.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.footnote2,
        )
    }
}
