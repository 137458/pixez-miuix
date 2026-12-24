package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.AppInfo
import com.perol.pixez.shared.data.repository.getLocalReleaseInfo
import com.perol.pixez.shared.data.repository.ReleaseInfo
import com.perol.pixez.shared.network.GitHubReleaseEndpoints
import com.perol.pixez.shared.platform.forAsset
import com.perol.pixez.shared.platform.installPathFor
import com.perol.pixez.shared.platform.UpdateDownloadState
import com.perol.pixez.shared.platform.updateProgressFraction
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.MarkdownText
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.runUpdatePrimaryAction
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.UPDATE_PAGE_PREVIEW_LINES
import com.perol.pixez.shared.ui.components.updateAsset
import com.perol.pixez.shared.ui.components.updateBrowserFallbackUrl
import com.perol.pixez.shared.ui.components.updateDialogNotesState
import com.perol.pixez.shared.ui.components.updateDialogProgressDetail
import com.perol.pixez.shared.ui.components.updatePrimaryCta
import com.perol.pixez.shared.ui.coui.component.CouiLinearProgressBar
import com.perol.pixez.shared.ui.coui.component.couiMarkdownColors
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiTextButton
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.ui.coui.core.CouiValueRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.LocalUpdateDownloader
import com.perol.pixez.shared.ui.LocalUpdateRepository
import com.perol.pixez.shared.ui.utils.openSafeUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import com.perol.pixez.shared.R

/**
 * COUI 更新设置页：折叠大标题顶栏 + 应用标识头 + 更新日志卡片 + 设置组 + 渠道组。
 *
 * 骨架改用 [CouiSettingsScaffold]：居上限宽、overscroll、底部悬浮底栏留白与顶栏覆盖区
 * 补偿都由骨架代付，页面不再自铺底色、不加状态栏内边距、也不再二次扣底部安全区。
 * 组内开关行换 core 的 [CouiToggleRow]，入口行换 [CouiValueRow]（副标题走 summary、
 * onClick 自动挂 Chevron），行间统一插 [CouiRowDivider]；主/次动作换 [CouiTextButton]
 * （主 CTA 实心胶囊、次级动作描边胶囊）。更新日志、进度轨道与版本弹窗仍是纯排版块。
 *
 * 检查更新、忽略版本、下载/安装/浏览器兜底与进程级下载器口径完全复用 MIUIX 版的
 * 计划函数；COUI 侧只重排视觉，不重写状态机。HyperOS 3 动效开关只作用于 MIUIX 背景，
 * 不在 COUI 皮肤内提供。
 */
@Composable
internal fun CouiUpdateSettingScreen(
    onBack: () -> Unit,
) {
    val settingsRepository = LocalSettingsRepository.current
    val updateRepository = LocalUpdateRepository.current
    val strings = LocalStrings.current
    val coroutineScope = rememberCoroutineScope()
    val toastSink = LocalToastSink.current

    var releaseInfo by remember {
        mutableStateOf<ReleaseInfo?>(updateRepository.cachedReleaseInfo ?: getLocalReleaseInfo())
    }
    var isChecking by remember { mutableStateOf(false) }
    // 检查失败与「已是最新」必须区分：网络或限流失败时不能继续声称已是最新。
    var checkFailed by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }
    // 全局更新弹窗会写同一个 key：订阅设置变更版本号派生，避免页面快照与外部写入不同步。
    val settingsChangeVersion = settingsRepository.changeVersion.collectAsState().value
    val ignoredVersion = remember(settingsChangeVersion) { settingsRepository.ignoreUpdateVersion }
    var autoCheckUpdate by remember(settingsChangeVersion) { mutableStateOf(settingsRepository.autoCheckUpdate) }

    val updateDownloader = LocalUpdateDownloader.current
    val rawDownloadState by updateDownloader.state.collectAsState()
    val hasNew = releaseInfo?.isNew == true
    val updateAsset = remember(releaseInfo) { releaseInfo?.updateAsset() }
    val downloadState = remember(rawDownloadState, updateAsset) { rawDownloadState.forAsset(updateAsset) }
    LaunchedEffect(updateAsset) { updateDownloader.syncTarget(updateAsset) }

    suspend fun doCheck(userInitiated: Boolean = false) {
        if (isChecking) return
        try {
            isChecking = true
            updateRepository.fetchLatestReleaseInfo()
                .onSuccess { info ->
                    releaseInfo = info
                    checkFailed = false
                    if (info.isNew && userInitiated) {
                        showDialog = true
                    } else if (!info.isNew && userInitiated) {
                        toastSink(ToastData(strings.updateLatest.format(AppInfo.VERSION_NAME), ToastType.Normal))
                    }
                }
                .onFailure { error ->
                    checkFailed = true
                    if (userInitiated) {
                        toastSink(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                    }
                }
        } finally {
            isChecking = false
        }
    }

    LaunchedEffect(Unit) {
        doCheck(userInitiated = false)
    }

    CouiSettingsScaffold(
        title = strings.settingUpdate,
        onBack = onBack,
    ) {
        item(key = "coui_update_hero", contentType = "hero") {
            CouiUpdateHero(
                isChecking = isChecking,
                hasNew = hasNew,
                checkFailed = checkFailed,
                releaseVersionName = releaseInfo?.versionName.orEmpty(),
            )
        }

        val changelogRelease = releaseInfo
        if (changelogRelease != null) {
            item(key = "coui_update_changelog", contentType = "section") {
                CouiChangelogSection(
                    releaseInfo = changelogRelease,
                    hasNew = hasNew,
                    downloadState = downloadState,
                    updateAsset = updateAsset,
                )
            }
        }

        item(key = "coui_update_settings", contentType = "section") {
            CouiSettingSection(title = strings.updateSectionSettings) {
                CouiToggleRow(
                    title = strings.updateAutoCheck,
                    summary = strings.updateAutoCheckSummary,
                    checked = autoCheckUpdate,
                    onCheckedChange = { checked ->
                        autoCheckUpdate = checked
                        coroutineScope.launch {
                            withContext(Dispatchers.Default) {
                                settingsRepository.autoCheckUpdate = checked
                            }
                        }
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.updateIgnoreVersion,
                    summary = when {
                        isChecking -> strings.loading
                        !hasNew && checkFailed -> strings.updateCheckFailed
                        !hasNew -> strings.updateLatest.format(AppInfo.VERSION_NAME)
                        ignoredVersion == releaseInfo?.versionName -> strings.updateIgnoreVersionIgnored
                        else -> strings.updateIgnoreVersionSummary.format(releaseInfo?.versionName.orEmpty())
                    },
                    checked = hasNew && ignoredVersion == releaseInfo?.versionName,
                    enabled = hasNew,
                    onCheckedChange = { checked ->
                        if (hasNew) {
                            val newValue = if (checked) releaseInfo?.versionName else null
                            coroutineScope.launch {
                                withContext(Dispatchers.Default) {
                                    settingsRepository.ignoreUpdateVersion = newValue
                                }
                            }
                        }
                    },
                )
            }
        }

        item(key = "coui_update_channel", contentType = "section") {
            CouiSettingSection(title = strings.updateSectionChannel) {
                CouiValueRow(
                    title = strings.updateManualCheck,
                    summary = if (isChecking) {
                        strings.updateManualCheckSummaryChecking
                    } else {
                        strings.updateManualCheckSummaryIdle
                    },
                    onClick = {
                        coroutineScope.launch { doCheck(userInitiated = true) }
                    },
                )
                if (isChecking) {
                    // 手动检查期间补不定态进度：与 MIUIX 版行内 InfiniteProgressIndicator 同一口径。
                    CouiLinearProgressBar(
                        progress = null,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                CouiRowDivider()
                CouiValueRow(
                    title = "GitHub Releases",
                    summary = strings.updateGithubReleasesSummary,
                    onClick = {
                        openSafeUrl(GitHubReleaseEndpoints.RELEASES_PAGE, strings, onError = { message ->
                            toastSink(ToastData(message, ToastType.Error))
                        })
                    },
                )
            }
        }
    }

    // 委托属性无法智能转换，先落到局部变量并常驻组合以保留退场动画。
    val dialogReleaseInfo = releaseInfo
    if (dialogReleaseInfo != null) {
        CouiUpdateDialog(
            releaseInfo = dialogReleaseInfo,
            onDismiss = { showDialog = false },
            onUpdate = { url ->
                showDialog = false
                openSafeUrl(url, strings, onError = { message ->
                    toastSink(ToastData(message, ToastType.Error))
                })
            },
            onIgnore = { version ->
                coroutineScope.launch {
                    withContext(Dispatchers.Default) {
                        settingsRepository.ignoreUpdateVersion = version
                    }
                }
                showDialog = false
            },
            visible = showDialog,
        )
    }
}

/** 应用信息与检查状态。 */
@Composable
private fun CouiUpdateHero(
    isChecking: Boolean,
    hasNew: Boolean,
    checkFailed: Boolean,
    releaseVersionName: String,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_pixez_logo),
                contentDescription = strings.logoContentDescription,
                modifier = Modifier.size(56.dp),
            )
        }
        Text(
            text = "PixEz MIUIX",
            kind = CouiTextKind.GroupTitle,
            color = scheme.onSurface,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        Text(
            text = when {
                isChecking -> strings.updateChecking
                hasNew -> strings.updateFoundNew.format(releaseVersionName, AppInfo.VERSION_NAME)
                checkFailed -> strings.updateCheckFailed
                else -> strings.updateLatest.format(AppInfo.VERSION_NAME)
            },
            kind = CouiTextKind.ItemSummary,
            color = when {
                hasNew -> scheme.accent
                checkFailed -> CouiDialogDefaults.colors(CouiTheme.isDark).destructive
                else -> scheme.onSurfaceVariant
            },
        )
    }
}

/** 更新日志卡片：Markdown 说明、下载进度与下载/安装/浏览器入口。 */
@Composable
private fun CouiChangelogSection(
    releaseInfo: ReleaseInfo,
    hasNew: Boolean,
    downloadState: UpdateDownloadState,
    updateAsset: com.perol.pixez.shared.platform.UpdateAsset?,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    val toastSink = LocalToastSink.current
    val updateDownloader = LocalUpdateDownloader.current
    val changelogTitle = if (hasNew) {
        strings.updateChangelogTitle.format(releaseInfo.versionName)
    } else {
        strings.updateCurrentChangelog.format(releaseInfo.versionName)
    }

    CouiSettingSection(title = changelogTitle) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = releaseInfo.title.takeIf { it.isNotBlank() } ?: strings.updateNewRelease,
                kind = CouiTextKind.ItemTitle,
                color = scheme.onSurface,
            )

            val displayChangelog = when {
                !releaseInfo.changelog.isNullOrBlank() -> releaseInfo.changelog.orEmpty()
                !hasNew && AppInfo.CURRENT_CHANGELOG.isNotBlank() -> AppInfo.CURRENT_CHANGELOG
                else -> strings.updateChangelogEmpty
            }
            var notesExpanded by remember(displayChangelog) { mutableStateOf(false) }
            val notesState = remember(displayChangelog, notesExpanded) {
                updateDialogNotesState(displayChangelog, notesExpanded, UPDATE_PAGE_PREVIEW_LINES)
            }
            MarkdownText(
                markdown = notesState.visibleMarkdown.ifBlank { strings.updateChangelogEmpty },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                baseFontSize = 14,
                colors = couiMarkdownColors(),
                onLinkClick = { url ->
                    openSafeUrl(url, strings, onError = { message ->
                        toastSink(ToastData(message, ToastType.Error))
                    })
                },
            )
            if (notesState.hiddenLineCount > 0 || notesExpanded) {
                CouiTextButton(
                    text = if (notesExpanded) strings.collapse else strings.expand,
                    onClick = { notesExpanded = !notesExpanded },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    filled = false,
                )
            }

            if (downloadState is UpdateDownloadState.Downloading) {
                CouiUpdateProgress(downloadState)
            }

            if (downloadState is UpdateDownloadState.Failed) {
                Text(
                    text = strings.updateDownloadFailed,
                    kind = CouiTextKind.ItemSummary,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            val primaryCta = updatePrimaryCta(hasNew, updateAsset != null, downloadState, strings)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (downloadState is UpdateDownloadState.Downloading) {
                    CouiTextButton(
                        text = strings.updateCancelDownload,
                        onClick = updateDownloader::cancel,
                        filled = false,
                    )
                } else {
                    CouiTextButton(
                        text = primaryCta.text,
                        onClick = {
                            val error = runUpdatePrimaryAction(
                                action = primaryCta.action,
                                asset = updateAsset,
                                downloader = updateDownloader,
                                installPath = downloadState.installPathFor(updateAsset),
                                installFailedMessage = strings.updateInstallFailed,
                                openBrowser = {
                                    val url = if (!hasNew) {
                                        releaseInfo.releaseUrl
                                    } else {
                                        updateBrowserFallbackUrl(releaseInfo)
                                    }
                                    if (!url.isNullOrBlank()) {
                                        openSafeUrl(url, strings, onError = { message ->
                                            toastSink(ToastData(message, ToastType.Error))
                                        })
                                    }
                                },
                            )
                            if (error != null) {
                                toastSink(ToastData(error, ToastType.Error))
                            }
                        },
                        enabled = primaryCta.enabled,
                        filled = true,
                    )
                }
                if (hasNew && updateAsset != null && downloadState !is UpdateDownloadState.Downloading) {
                    CouiTextButton(
                        text = strings.updateOpenInBrowser,
                        onClick = {
                            openSafeUrl(updateBrowserFallbackUrl(releaseInfo), strings, onError = { message ->
                                toastSink(ToastData(message, ToastType.Error))
                            })
                        },
                        modifier = Modifier.padding(top = 8.dp),
                        filled = false,
                    )
                }
            }
        }
    }
}

/** 下载进度：与更新弹窗共用 [CouiLinearProgressBar]，总长未知时展示不定态流光。 */
@Composable
private fun CouiUpdateProgress(
    state: UpdateDownloadState.Downloading,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    val progress = if (state.total > 0L) updateProgressFraction(state.downloaded, state.total) else null
    Column(modifier = Modifier.padding(top = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = strings.updateDownloading,
                kind = CouiTextKind.ItemSummary,
                color = scheme.accent,
            )
            Text(
                text = updateDialogProgressDetail(state, strings),
                kind = CouiTextKind.ItemSummary,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        CouiLinearProgressBar(progress = progress)
    }
}
