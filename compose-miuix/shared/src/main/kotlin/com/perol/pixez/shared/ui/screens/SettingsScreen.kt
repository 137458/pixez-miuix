package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.i18n.formatFileSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.model.isLoggedIn
import com.perol.pixez.shared.platform.openDefaultAppSettings
import com.perol.pixez.shared.AppInfo
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.containerTransitionBounds
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.LocalBoardRepository
import com.perol.pixez.shared.ui.LocalUpdateRepository
import com.perol.pixez.shared.ui.state.rememberAccountSession
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.lazy.rememberLazyListState
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.squircle.squircleClip

/**
 * 设置页：按 7 个分组展示入口。
 *
 * 1 账号管理（账号卡片、我的资料与收藏、账号管理、账号信息；凭证失效时给出重新登录入口）；
 * 2 外观与显示（主题、布局、语言、欢迎页、分享格式、新手向导）；
 * 3 画质与保存（画质、下载设置、下载任务、下载历史）；
 * 4 浏览与交互（交互设置、小部件推荐类型、历史记录、收藏标签）；
 * 5 内容过滤与屏蔽（屏蔽设置）；
 * 6 网络、缓存与数据（默认打开链接、网络、清除缓存、数据导出）；
 * 7 关于与更新（公告板、更新设置、关于 PixEz）。
 */
@OptIn(ExperimentalScrollBarApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onUserClick: (Long) -> Unit = {},
    onUserBookmarksClick: (Long) -> Unit = {},
    onAboutClick: () -> Unit,
    onShieldClick: () -> Unit,
    onLoginClick: () -> Unit,
    onDownloadHistoryClick: () -> Unit,
    onThemeSettingClick: () -> Unit,
    onNetworkSettingClick: () -> Unit,
    onDownloadSettingClick: () -> Unit,
    onLayoutSettingClick: () -> Unit,
    onLanguageSettingClick: () -> Unit,
    onWidgetRecommendSettingClick: () -> Unit,
    onInteractionSettingClick: () -> Unit,
    onQualitySettingClick: () -> Unit,
    onCopyTextSettingClick: () -> Unit,
    onWelcomePageSettingClick: () -> Unit,
    onBookTagClick: () -> Unit,
    onUpdateSettingClick: () -> Unit,
    onAccountEditClick: () -> Unit,
    onAccountManageClick: () -> Unit = {},
    onHistoryClick: () -> Unit,
    onDownloadTaskClick: () -> Unit,
    onDataExportClick: () -> Unit,
    onBoardClick: () -> Unit,
    onGuideClick: () -> Unit,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val accountRepository = LocalAccountRepository.current
    val boardRepository = LocalBoardRepository.current
    val updateRepository = LocalUpdateRepository.current
    val coroutineScope = rememberCoroutineScope()
    val context = LocalPlatformContext.current

    var isLoggingOut by rememberSaveable { mutableStateOf(false) }

    // 清除缓存的加载态与占用统计；缓存体积使用 rememberSaveable 保留，避免退栈重建时文本行跳变。
    var isClearingCache by remember { mutableStateOf(false) }
    var cacheSizeBytes by rememberSaveable { mutableLongStateOf(0L) }
    val toastSink = LocalToastSink.current

    LaunchedEffect(isClearingCache) {
        if (isClearingCache) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val imageLoader = SingletonImageLoader.get(context)
            cacheSizeBytes = imageLoader.diskCache?.size ?: 0L
        }
    }

    // 当前账号信息来自统一会话缓存，退栈重建首帧即保持原高度；登出后本地置空。
    val (sessionAccount, _) = rememberAccountSession()
    var currentAccount by remember(sessionAccount) { mutableStateOf(sessionAccount) }

    // 公告板与版本更新缓存：避免返回设置页时条目数先少后多引起列表位移。
    var boardList by remember(boardRepository) { mutableStateOf(boardRepository.cachedBoardList) }
    val settingsRepository = LocalSettingsRepository.current
    var releaseInfo by remember(updateRepository) { mutableStateOf(updateRepository.cachedReleaseInfo) }
    // 订阅设置变更版本号：忽略某版本后 ignoreUpdateVersion 变化时更新行的徽标要随之刷新。
    val changeVersion = settingsRepository.changeVersion.collectAsState().value

    // 页面进入时异步加载公告列表与最新版本信息。
    LaunchedEffect(boardRepository) {
        boardList = suspendRunCatchingNonCancel { boardRepository.loadBoardList() }
            .onFailure { Napier.w(tag = "BoardList", throwable = it) { "加载公告板列表失败(SettingsScreen)" } }
            .getOrNull()
    }
    LaunchedEffect(Unit) {
        updateRepository.fetchLatestReleaseInfo().onSuccess { info ->
            releaseInfo = info
        }
    }

    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingsTitle,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) { paddingValues ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.surface)
                    .blurBackdropSource(backdrop),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = paddingValues,
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                        .fillMaxWidth()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                ) {

            // ── 1. 账号管理 ──
            item(key = "settings_account", contentType = "section") {
                SmallTitle(text = strings.settingSectionAccount)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    AccountSection(
                        account = currentAccount,
                        isLoggingOut = isLoggingOut,
                        onLoginClick = onLoginClick,
                        onUserClick = onUserClick,
                        onLogoutClick = {
                            if (isLoggingOut) return@AccountSection
                            coroutineScope.launch {
                                try {
                                    isLoggingOut = true
                                    suspendRunCatchingNonCancel { accountRepository.logout() }
                                        .onSuccess { currentAccount = null }
                                } finally {
                                    isLoggingOut = false
                                }
                            }
                        },
                        strings = strings,
                    )
                    if (currentAccount.isLoggedIn) {
                        val currentUserId = currentAccount?.userId?.toLongOrNull()
                        if (currentUserId != null) {
                            ArrowPreference(
                                title = strings.settingMyProfileAndBookmarks,
                                summary = strings.settingMyProfileAndBookmarksSummary,
                                onClick = { onUserBookmarksClick(currentUserId) },
                                modifier = Modifier.containerTransitionBounds(Config.UserDetail(currentUserId, initialTab = 1)),
                            )
                        }
                        ArrowPreference(
                            title = strings.accountManageTitle,
                            summary = strings.settingAccountManageSummary,
                            onClick = onAccountManageClick,
                            modifier = Modifier.containerTransitionBounds(Config.AccountManage),
                        )
                        ArrowPreference(
                            title = strings.settingAccountInfo,
                            summary = strings.settingAccountInfoSummary,
                            onClick = onAccountEditClick,
                            modifier = Modifier.containerTransitionBounds(Config.AccountEdit),
                        )
                    } else if (currentAccount != null) {
                        // 凭证失效但账号行保留：账号管理入口已隐藏，明确告知需重新登录并给出可点入口。
                        ArrowPreference(
                            title = strings.btnRelogin,
                            summary = strings.settingAccountExpiredHint,
                            onClick = onLoginClick,
                        )
                        ArrowPreference(
                            title = strings.accountManageTitle,
                            summary = strings.settingAccountManageSummary,
                            onClick = onAccountManageClick,
                            modifier = Modifier.containerTransitionBounds(Config.AccountManage),
                        )
                    }
                }
            }

            // ── 2. 外观与显示 ──
            item(key = "settings_appearance", contentType = "section") {
                SmallTitle(text = strings.settingSectionAppearance)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = strings.settingTheme,
                        summary = strings.settingThemeSummary,
                        onClick = onThemeSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.ThemeSetting),
                    )
                    ArrowPreference(
                        title = strings.settingLayout,
                        summary = strings.settingLayoutSummary,
                        onClick = onLayoutSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.LayoutSetting),
                    )
                    ArrowPreference(
                        title = strings.settingLanguage,
                        summary = strings.settingLanguageSummary,
                        onClick = onLanguageSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.LanguageSetting),
                    )
                    ArrowPreference(
                        title = strings.settingWelcomePage,
                        summary = strings.settingWelcomePageSummary,
                        onClick = onWelcomePageSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.WelcomePageSetting),
                    )
                    ArrowPreference(
                        title = strings.settingShareFormat,
                        summary = strings.settingShareFormatSummary,
                        onClick = onCopyTextSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.CopyTextSetting),
                    )
                    ArrowPreference(
                        title = strings.settingGuideWizard,
                        summary = strings.settingGuideWizardSummary,
                        onClick = onGuideClick,
                    )
                }
            }

            // ── 3. 画质与保存 ──
            item(key = "settings_quality", contentType = "section") {
                SmallTitle(text = strings.settingSectionQualitySave)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = strings.settingQuality,
                        summary = strings.settingQualitySummary,
                        onClick = onQualitySettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.QualitySetting),
                    )
                    ArrowPreference(
                        title = strings.settingDownload,
                        summary = strings.settingDownloadSummary,
                        onClick = onDownloadSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.DownloadSetting),
                    )
                    ArrowPreference(
                        title = strings.settingDownloadTask,
                        summary = strings.settingDownloadTaskSummary,
                        onClick = onDownloadTaskClick,
                        modifier = Modifier.containerTransitionBounds(Config.DownloadTask),
                    )
                    ArrowPreference(
                        title = strings.settingDownloadHistory,
                        summary = strings.settingDownloadHistorySummary,
                        onClick = onDownloadHistoryClick,
                        modifier = Modifier.containerTransitionBounds(Config.DownloadHistory),
                    )
                }
            }

            // ── 4. 浏览与交互 ──
            item(key = "settings_general", contentType = "section") {
                SmallTitle(text = strings.settingSectionGeneral)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = strings.interactionSettingTitle,
                        summary = strings.settingInteractionSummary,
                        onClick = onInteractionSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.InteractionSetting),
                    )
                    ArrowPreference(
                        title = strings.settingWidgetRecommend,
                        summary = strings.settingWidgetRecommendSummary,
                        onClick = onWidgetRecommendSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.WidgetRecommendSetting),
                    )
                    ArrowPreference(
                        title = strings.settingHistory,
                        summary = strings.settingHistorySummary,
                        onClick = onHistoryClick,
                        modifier = Modifier.containerTransitionBounds(Config.History),
                    )
                    ArrowPreference(
                        title = strings.settingBookTags,
                        summary = strings.settingBookTagsSummary,
                        onClick = onBookTagClick,
                        modifier = Modifier.containerTransitionBounds(Config.BookTag),
                    )
                }
            }

            // ── 5. 内容过滤与屏蔽 ──
            item(key = "settings_shield", contentType = "section") {
                SmallTitle(text = strings.settingSectionShieldPrivacy)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = strings.settingShield,
                        summary = strings.settingShieldSummary,
                        onClick = onShieldClick,
                        modifier = Modifier.containerTransitionBounds(Config.Shield),
                    )
                }
            }

            // ── 6. 网络、缓存与数据 ──
            item(key = "settings_system_network", contentType = "section") {
                SmallTitle(text = strings.settingSectionSystemNetwork)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    BasicComponent(
                        title = strings.platformSettingDefaultOpenLinks,
                        summary = strings.platformSettingDefaultOpenLinksSummary,
                        onClick = { openDefaultAppSettings() },
                    )
                    ArrowPreference(
                        title = strings.settingNetwork,
                        summary = strings.settingNetworkSummary,
                        onClick = onNetworkSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.NetworkSetting),
                    )
                    BasicComponent(
                        title = strings.settingClearCache,
                        summary = if (isClearingCache) {
                            strings.clearingCache
                        } else {
                            val sizeStr = formatFileSize(cacheSizeBytes, gbDecimals = 2)
                            "${strings.settingClearCacheSummary} ($sizeStr)"
                        },
                        onClick = {
                            if (isClearingCache) return@BasicComponent
                            coroutineScope.launch {
                                isClearingCache = true
                                val result = try {
                                    val imageLoader = SingletonImageLoader.get(context)
                                    imageLoader.memoryCache?.clear()
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        imageLoader.diskCache?.clear()
                                    }
                                    cacheSizeBytes = 0L
                                    Result.success(Unit)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    Result.failure(e)
                                } finally {
                                    isClearingCache = false
                                }
                                toastSink(
                                    if (result.isSuccess) {
                                        ToastData(strings.cacheCleared, ToastType.Success)
                                    } else {
                                        ToastData(PixivApiErrorFormatter.format(result.exceptionOrNull(), strings), ToastType.Error)
                                    },
                                )
                            }
                        },
                    )
                    ArrowPreference(
                        title = strings.settingDataExport,
                        summary = strings.settingDataExportSummary,
                        onClick = onDataExportClick,
                        modifier = Modifier.containerTransitionBounds(Config.DataExport),
                    )
                }
            }

            // ── 7. 关于与更新 ──
            item(key = "settings_about", contentType = "section") {
                SmallTitle(text = strings.settingSectionAbout)
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    if (!boardList.isNullOrEmpty()) {
                        ArrowPreference(
                            title = strings.settingBoard,
                            summary = strings.settingBoardSummary,
                            onClick = onBoardClick,
                            modifier = Modifier.containerTransitionBounds(Config.Board),
                        )
                    }
                    val hasNewUpdate = remember(releaseInfo, settingsRepository.ignoreUpdateVersion, changeVersion) {
                        releaseInfo?.isNew == true &&
                            releaseInfo?.versionName != settingsRepository.ignoreUpdateVersion
                    }
                    ArrowPreference(
                        title = strings.settingUpdate,
                        summary = if (hasNewUpdate) strings.updateFoundNew.format(releaseInfo?.versionName ?: "", AppInfo.VERSION_NAME) else strings.settingUpdateSummary,
                        onClick = onUpdateSettingClick,
                        modifier = Modifier.containerTransitionBounds(Config.UpdateSetting),
                        endActions = {
                            if (hasNewUpdate) {
                                top.yukonga.miuix.kmp.basic.Badge(modifier = Modifier.padding(end = 4.dp))
                            }
                        },
                    )
                    ArrowPreference(
                        title = strings.settingAbout,
                        summary = "${strings.version} ${AppInfo.VERSION_NAME}",
                        onClick = onAboutClick,
                        modifier = Modifier.containerTransitionBounds(Config.About),
                    )
                }
            }
        }
    }

    VerticalScrollBar(
        adapter = rememberScrollBarAdapter(listState),
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight(),
        trackPadding = paddingValues,
    )
}
}
}

/**
 * 账号分组：已登录展示头像与账号信息，未登录提供登录入口。
 */
@Composable
private fun AccountSection(
    account: AccountPersist?,
    isLoggingOut: Boolean,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onUserClick: (Long) -> Unit,
    strings: com.perol.pixez.shared.ui.i18n.AppStrings,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (account != null) {
            val targetUserId = account.userId.toLongOrNull()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(12.dp)
                    .then(
                        if (targetUserId != null) Modifier.clickable { onUserClick(targetUserId) } else Modifier
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PixivAsyncImage(
                    model = account.userImage,
                    contentDescription = account.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = account.name,
                        style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.title3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = strings.accountHandle.format(account.account),
                        style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = strings.accountIdLabel.format(account.userId),
                        style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.footnote2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Button(
                onClick = onLogoutClick,
                enabled = !isLoggingOut,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (isLoggingOut) strings.loggingOut else strings.logout)
            }
        } else {
            Text(
                text = strings.notLoggedIn,
                style = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body1,
            )
            Button(
                onClick = onLoginClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = strings.goLogin)
            }
        }
    }
}


