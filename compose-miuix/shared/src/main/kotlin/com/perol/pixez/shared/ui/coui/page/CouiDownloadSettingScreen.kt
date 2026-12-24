package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.Dialog
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.platform.FileLocator
import com.perol.pixez.shared.platform.rememberDirectoryPicker
import com.perol.pixez.shared.platform.rememberSafTreePicker
import com.perol.pixez.shared.platform.SafTreeUriDisplay
import com.perol.pixez.shared.platform.SaveMode
import com.perol.pixez.shared.platform.SettingsSafTreeUriStore
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.coui.component.CouiActionChip
import com.perol.pixez.shared.ui.coui.component.CouiAssistChip
import com.perol.pixez.shared.ui.coui.component.couiDialogMaterialOrNull
import com.perol.pixez.shared.ui.coui.component.couiDialogPlacement
import com.perol.pixez.shared.ui.coui.component.couiPrimaryActionColors
import com.perol.pixez.shared.ui.coui.component.CouiTextInput
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.ui.coui.core.CouiValueRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.utils.insertTextAtSelection
import io.github.aakira.napier.Napier

/**
 * COUI 下载设置页：设置骨架 + 官方 Group 卡片（路径、保存格式、收藏联动）。
 *
 * 保存路径选择、面包屑逐级回退、格式模板编辑与全部开关语义保持不变；
 * 分组与行走 core 原语（Group + Item），输入框仍按 COUI 令牌自绘。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CouiDownloadSettingScreen(
    onBack: () -> Unit,
) {
    val settingsRepository = LocalSettingsRepository.current
    val strings = LocalStrings.current
    val toastSink = LocalToastSink.current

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
    var maxRunningTask by remember {
        mutableIntStateOf(DownloadRepository.coerceParallelTasks(settingsRepository.maxRunningTask))
    }
    val taskCountOptions = remember { DownloadRepository.PARALLEL_TASK_OPTIONS.map(Int::toString) }

    var showFormatDialog by rememberSaveable { mutableStateOf(false) }

    var defaultPrivateLike by remember { mutableStateOf(settingsRepository.defaultPrivateLike) }
    var autoTagWhenStar by remember { mutableStateOf(settingsRepository.autoTagWhenStar) }
    var followAfterStar by remember { mutableStateOf(settingsRepository.followAfterStar) }
    var saveAfterStar by remember { mutableStateOf(settingsRepository.saveAfterStar) }
    var starAfterSave by remember { mutableStateOf(settingsRepository.starAfterSave) }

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

    // 面包屑：把当前路径拆成可点击前缀，保留 MIUIX 版的逐级回退能力。
    val breadcrumbs: List<Pair<String, String>> = remember(effectiveStorePath) {
        // 只对绝对文件路径拆面包屑：SAF 非 primary:/raw: 分支返回完整 content:// URI，
        // 按 / 拆分会写出 content: 之类非法路径。
        if (!effectiveStorePath.startsWith("/") || effectiveStorePath.contains("://")) {
            return@remember emptyList()
        }
        val isWindows = effectiveStorePath.contains('\\') ||
            (effectiveStorePath.length >= 2 && effectiveStorePath[1] == ':')
        val separator = if (isWindows) "\\" else "/"
        val rawSegments = effectiveStorePath.split('/', '\\').filter { it.isNotBlank() }
        val items = mutableListOf<Pair<String, String>>()
        var currentAcc = if (!isWindows && effectiveStorePath.startsWith("/")) "/" else ""
        rawSegments.forEach { seg ->
            currentAcc = if (currentAcc.isEmpty() || currentAcc == "/" || currentAcc.endsWith("\\")) {
                currentAcc + seg
            } else {
                currentAcc + separator + seg
            }
            items.add(seg to currentAcc)
        }
        items
    }

    CouiSettingsScaffold(
        title = strings.settingDownload,
        onBack = onBack,
    ) {
        item(key = "coui_download_path", contentType = "section") {
            CouiSettingSection(title = strings.downloadSectionSavePath) {
                CouiValueRow(
                    title = strings.dialogSavePath,
                    summary = effectiveStorePath,
                    onClick = { pickDirectory() },
                )
                if (breadcrumbs.isNotEmpty()) {
                    CouiRowDivider()
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        breadcrumbs.forEach { (segment, path) ->
                            CouiAssistChip(
                                text = segment,
                                selected = path == effectiveStorePath,
                                onClick = {
                                    if (path.isNotBlank() && path != effectiveStorePath) {
                                        storePath = path
                                        settingsRepository.storePath = path
                                    } else {
                                        pickDirectory()
                                    }
                                },
                            )
                        }
                    }
                }
                CouiRowDivider()
                CouiMenuSelectRow(
                    title = strings.dialogSaveMode,
                    items = saveModeOptions,
                    selectedIndex = saveModeIndex,
                    onSelect = { index ->
                        val mode = index.coerceIn(
                            SaveMode.STORAGE_MEDIA_STORE,
                            SaveMode.STORAGE_SAF,
                        )
                        saveModeIndex = mode
                        settingsRepository.saveMode = mode
                    },
                )
                if (saveModeIndex == SaveMode.STORAGE_SAF) {
                    CouiRowDivider()
                    CouiValueRow(
                        title = strings.dialogSavePath,
                        summary = safTreeSummary,
                        onClick = { pickSafTree() },
                    )
                }
                CouiRowDivider()
                CouiValueRow(
                    title = strings.downloadTaskShowInFolder,
                    onClick = {
                        val opened = runCatching {
                            FileLocator().showInFileManager(effectiveStorePath)
                        }.onFailure {
                            Napier.e("打开所在文件夹失败 storePath=$effectiveStorePath", it)
                        }.getOrDefault(false)
                        val openedAfterCreate = opened || runCatching {
                            okio.FileSystem.SYSTEM.createDirectories(
                                with(okio.Path) { effectiveStorePath.toPath() },
                            )
                            FileLocator().showInFileManager(effectiveStorePath)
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
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.downloadSingleFolder,
                    summary = strings.downloadSingleFolderSummary,
                    checked = singleFolder,
                    onCheckedChange = { checked ->
                        singleFolder = checked
                        settingsRepository.singleFolder = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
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

        item(key = "coui_download_format", contentType = "section") {
            CouiSettingSection(title = strings.downloadSectionSaveFormat) {
                CouiValueRow(
                    title = strings.dialogSaveFormat,
                    summary = format,
                    onClick = { showFormatDialog = true },
                )
                CouiRowDivider()
                CouiMenuSelectRow(
                    title = strings.dialogTaskCount,
                    items = taskCountOptions,
                    selectedIndex = (maxRunningTask - 1).coerceIn(0, taskCountOptions.lastIndex),
                    onSelect = { index ->
                        val count = index + 1
                        maxRunningTask = count
                        settingsRepository.maxRunningTask = count
                    },
                )
            }
        }

        item(key = "coui_download_file_name_eval", contentType = "section") {
            CouiFileNameEvalSettingSection()
        }

        item(key = "coui_download_bookmark", contentType = "section") {
            CouiSettingSection(title = strings.downloadSectionBookmarkActions) {
                CouiToggleRow(
                    title = strings.defaultPrivateLike,
                    summary = if (defaultPrivateLike) {
                        strings.defaultPrivateLikeSummaryOn
                    } else {
                        strings.defaultPrivateLikeSummaryOff
                    },
                    checked = defaultPrivateLike,
                    onCheckedChange = { checked ->
                        defaultPrivateLike = checked
                        settingsRepository.defaultPrivateLike = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.autoTagWhenStar,
                    summary = if (autoTagWhenStar) {
                        strings.autoTagWhenStarSummaryOn
                    } else {
                        strings.autoTagWhenStarSummaryOff
                    },
                    checked = autoTagWhenStar,
                    onCheckedChange = { checked ->
                        autoTagWhenStar = checked
                        settingsRepository.autoTagWhenStar = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.feedSettingFollowAfterStar,
                    summary = if (followAfterStar) {
                        strings.feedSettingFollowAfterStarSummaryOn
                    } else {
                        strings.feedSettingFollowAfterStarSummaryOff
                    },
                    checked = followAfterStar,
                    onCheckedChange = { checked ->
                        followAfterStar = checked
                        settingsRepository.followAfterStar = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.saveAfterStar,
                    summary = if (saveAfterStar) {
                        strings.saveAfterStarSummaryOn
                    } else {
                        strings.saveAfterStarSummaryOff
                    },
                    checked = saveAfterStar,
                    onCheckedChange = { checked ->
                        saveAfterStar = checked
                        settingsRepository.saveAfterStar = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.starAfterSave,
                    summary = if (starAfterSave) {
                        strings.starAfterSaveSummaryOn
                    } else {
                        strings.starAfterSaveSummaryOff
                    },
                    checked = starAfterSave,
                    onCheckedChange = { checked ->
                        starAfterSave = checked
                        settingsRepository.starAfterSave = checked
                    },
                )
            }
        }
    }

    CouiSaveFormatDialog(
        visible = showFormatDialog,
        initialFormat = format,
        onDismiss = { showFormatDialog = false },
        onConfirm = { trimmed ->
            format = trimmed
            settingsRepository.format = trimmed
            showFormatDialog = false
        },
    )
}

/** 保存格式编辑弹窗：多行输入 + 占位符胶囊，确认后去空格保存。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CouiSaveFormatDialog(
    visible: Boolean,
    initialFormat: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val strings = LocalStrings.current
    var fieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = initialFormat,
                selection = TextRange(initialFormat.length),
            ),
        )
    }
    LaunchedEffect(visible) {
        if (visible) {
            fieldValue = TextFieldValue(
                text = initialFormat,
                selection = TextRange(initialFormat.length),
            )
        }
    }
    val chips = remember(strings) {
        listOf(
            strings.copyTextChipIllustId to "{illust_id}",
            strings.copyTextChipPart to "{part}",
            strings.copyTextChipTitle to "{title}",
            strings.copyTextChipUserId to "{user_id}",
            strings.copyTextChipUserName to "{user_name}",
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        visible = visible,
        material = couiDialogMaterialOrNull(),
        title = strings.dialogSaveFormat,
        placement = couiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = strings.confirm,
            style = CouiDialogActionStyle.Primary,
            colors = couiPrimaryActionColors(),
            onClick = { onConfirm(fieldValue.text.trim()) },
        ),
        dismissAction = CouiDialogAction(
            text = strings.cancel,
            onClick = onDismiss,
        ),
    ) {
        CouiFormatField(
            value = fieldValue,
            onValueChange = { fieldValue = it },
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chips.forEach { (label, text) ->
                CouiActionChip(
                    text = label,
                    onClick = { fieldValue = insertTextAtSelection(fieldValue, text) },
                )
            }
        }
    }
}

/** 弹窗输入框：统一走 CouiTextInput，48dp 触区与弹层内其它控件对齐。 */
@Composable
private fun CouiFormatField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
) {
    CouiTextInput(
        value = value,
        onValueChange = onValueChange,
        minHeight = 48.dp,
        modifier = Modifier.fillMaxWidth(),
    )
}
