package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop

import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.LocalUserRepository
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.i18n.format
import com.perol.pixez.shared.ui.components.AddTagDialog
import com.perol.pixez.shared.ui.components.ConfirmDialog
import com.perol.pixez.shared.ui.components.DelayedClearEffect
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.actionFailureToast
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.foundation.background
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.ShieldAiPreferenceLoad
import com.perol.pixez.shared.ui.state.loadShieldAiPreference
import com.perol.pixez.shared.ui.state.rememberAccountSession
import com.perol.pixez.shared.ui.state.rememberShieldBansState

/**
 * 删除目标：标签、画师或作品。
 */
private sealed class DeleteTarget {
    data class Tag(val tag: BanRepository.BanTag) : DeleteTarget()
    data class User(val user: BanRepository.BanUser) : DeleteTarget()
    data class Illust(val illust: BanRepository.BanIllust) : DeleteTarget()
}

/**
 * 屏蔽设置页：管理本地屏蔽相关开关与列表入口。
 *
 * M48 已实现 AI 作品过滤开关；M49 新增屏蔽标签的展示、添加与删除；
 * M50 补齐被屏蔽画师与作品的展示、删除。
 */
@Composable
fun ShieldScreen(
    onBack: () -> Unit,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    val banRepository = LocalBanRepository.current
    val userRepository = LocalUserRepository.current
    val accountRepository = LocalAccountRepository.current
    val coroutineScope = rememberCoroutineScope()
    val accountSession = rememberAccountSession()
    val accountSessionKey = accountSession.user?.userId to accountSession.isLoggedIn

    // 敏感内容过滤与 AI 开关状态。
    var hIsNotAllow by remember { mutableStateOf(settingsRepository.hIsNotAllow) }
    var nsfwMask by remember { mutableStateOf(settingsRepository.nsfwMask) }
    var banAIIllust by remember { mutableStateOf(settingsRepository.banAIIllust) }
    var feedAIBadge by remember { mutableStateOf(settingsRepository.feedAIBadge) }

    // 账号级 AI 作品显示偏好：原独立二级页并入本页，避免只有一个设置项的跳转层级。
    // null 表示未登录或尚未加载完成，此时不展示选项；更新期间禁用选项防止重复提交。
    var showAI by remember(accountSessionKey) { mutableStateOf<Boolean?>(null) }
    var aiLoadError by remember(accountSessionKey) { mutableStateOf<Throwable?>(null) }
    var aiLoadAttempt by remember { mutableIntStateOf(0) }
    var isUpdatingAI by remember(accountSessionKey) { mutableStateOf(false) }

    // 分组操作加载态；三张屏蔽列表及读取加载态由共享状态维护。
    var isAddingTag by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    // 添加 / 删除对话框状态。
    var showAddDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // 弹窗关闭后延迟清理引用，保证退场动画期间数据完整并不泄漏引用
    DelayedClearEffect(showDeleteDialog, deleteTarget) {
        deleteTarget = null
    }

    // 统一的 Toast 提示。
    val toastSink = LocalToastSink.current

    val strings = LocalStrings.current
    val shieldState = rememberShieldBansState(banRepository) { error ->
        Napier.e("加载屏蔽数据失败", error)
        toastSink(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
    }

    LaunchedEffect(accountSessionKey, aiLoadAttempt) {
        aiLoadError = null
        when (val loaded = loadShieldAiPreference(accountRepository, userRepository)) {
            is ShieldAiPreferenceLoad.Loaded -> showAI = loaded.showAI
            is ShieldAiPreferenceLoad.Failed -> {
                showAI = null
                aiLoadError = loaded.error
            }
            ShieldAiPreferenceLoad.NotLoggedIn -> showAI = null
        }
    }

    fun changeShowAI(value: Boolean) {
        if (isUpdatingAI || showAI == value) return
        coroutineScope.launch {
            isUpdatingAI = true
            suspendRunCatchingNonCancel { userRepository.updateUserAISettings(value) }
                .onSuccess { response -> showAI = response.showAI }
                .onFailure { error ->
                    Napier.e("更新 AI 显示设置失败", error)
                    toastSink(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
                }
            isUpdatingAI = false
        }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingShield,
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
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
            ) {
                // ── 1. 分级与敏感内容过滤 ──
                item {
                    SmallTitle(text = strings.shieldSectionContentFilter)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        top.yukonga.miuix.kmp.preference.SwitchPreference(
                            title = strings.interactionSettingHNotAllow,
                            summary = if (hIsNotAllow) strings.interactionSettingHNotAllowSummaryOn else strings.interactionSettingHNotAllowSummaryOff,
                            checked = hIsNotAllow,
                            onCheckedChange = { checked ->
                                hIsNotAllow = checked
                                settingsRepository.hIsNotAllow = checked
                            },
                        )
                        top.yukonga.miuix.kmp.preference.SwitchPreference(
                            title = strings.nsfwMask,
                            summary = if (nsfwMask) strings.nsfwMaskSummaryOn else strings.nsfwMaskSummaryOff,
                            checked = nsfwMask,
                            onCheckedChange = { checked ->
                                nsfwMask = checked
                                settingsRepository.nsfwMask = checked
                            },
                        )
                    }
                }

                // ── 2. AI 生成内容控制 ──
                item {
                    SmallTitle(text = strings.filterAi)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        top.yukonga.miuix.kmp.preference.SwitchPreference(
                            title = strings.banAIIllust,
                            summary = strings.banAIIllustSummary,
                            checked = banAIIllust,
                            onCheckedChange = { checked ->
                                banAIIllust = checked
                                settingsRepository.banAIIllust = checked
                            },
                        )
                        top.yukonga.miuix.kmp.preference.SwitchPreference(
                            title = strings.feedSettingAiBadge,
                            summary = if (feedAIBadge) strings.feedSettingAiBadgeSummaryOn else strings.feedSettingAiBadgeSummaryOff,
                            checked = feedAIBadge,
                            onCheckedChange = { checked ->
                                feedAIBadge = checked
                                settingsRepository.feedAIBadge = checked
                            },
                        )
                        val currentShowAI = showAI
                        val currentAiLoadError = aiLoadError
                        if (currentShowAI != null) {
                            top.yukonga.miuix.kmp.preference.RadioButtonPreference(
                                title = strings.aiDisplayShow,
                                summary = strings.aiDisplayShowSummary,
                                selected = currentShowAI,
                                onClick = { changeShowAI(true) },
                                enabled = !isUpdatingAI,
                            )
                            top.yukonga.miuix.kmp.preference.RadioButtonPreference(
                                title = strings.aiDisplayHidePartial,
                                summary = strings.aiDisplayHidePartialSummary,
                                selected = !currentShowAI,
                                onClick = { changeShowAI(false) },
                                enabled = !isUpdatingAI,
                            )
                        } else if (currentAiLoadError != null) {
                            BasicComponent(
                                title = strings.loadFailed,
                                summary = PixivApiErrorFormatter.format(currentAiLoadError, strings),
                                onClick = {
                                    aiLoadError = null
                                    aiLoadAttempt++
                                },
                            )
                        }
                    }
                }

            // 标签分组：展示、添加、删除。
            item {
                SmallTitle(text = strings.tags)
                top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.banTagCount.format(shieldState.banTags.size),
                            style = MiuixTheme.textStyles.body2,
                        )
                        IconButton(
                            onClick = { showAddDialog = true },
                            enabled = !shieldState.isLoading && !isAddingTag,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                                contentDescription = strings.btnAdd,
                            )
                        }
                    }
                    ChipFlowRow(
                        items = shieldState.banTags,
                        label = { it.name },
                        onClick = {
                            deleteTarget = DeleteTarget.Tag(it)
                            showDeleteDialog = true
                        },
                    )
                }
            }

            // 画师分组：仅展示与删除。
            item {
                SmallTitle(text = strings.author)
                top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(
                        text = strings.banUserCount.format(shieldState.banUsers.size),
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    ChipFlowRow(
                        items = shieldState.banUsers,
                        label = { it.name },
                        onClick = {
                            deleteTarget = DeleteTarget.User(it)
                            showDeleteDialog = true
                        },
                    )
                }
            }

            // 作品分组：仅展示与删除。
            item {
                SmallTitle(text = strings.shieldSectionBannedWorks)
                top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(
                        text = strings.banIllustCount.format(shieldState.banIllusts.size),
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    ChipFlowRow(
                        items = shieldState.banIllusts,
                        label = { it.name },
                        onClick = {
                            deleteTarget = DeleteTarget.Illust(it)
                            showDeleteDialog = true
                        },
                    )
                }
            }
        }
    }

        // 添加标签对话框。
        AddTagDialog(
            show = showAddDialog,
            title = strings.shieldAddTagTitle,
            summary = strings.shieldAddTagSummary,
            isLoading = isAddingTag,
            onDismiss = { showAddDialog = false },
            onConfirm = { name ->
                coroutineScope.launch {
                    isAddingTag = true
                    try {
                        suspendRunCatchingNonCancel {
                            banRepository.insertBanTag(name, translateName = "")
                        }.onSuccess {
                            settingsRepository.notifyFilterChanged()
                            showAddDialog = false
                            shieldState.refresh()
                        }.onFailure { e ->
                            Napier.e("添加屏蔽标签失败", e)
                            toastSink(actionFailureToast(strings.btnAdd, e, strings))
                        }
                    } finally {
                        isAddingTag = false
                    }
                }
            },
        )

        // 通用删除确认对话框。
        val (title, summary) = when (val pendingDelete = deleteTarget) {
            is DeleteTarget.Tag -> strings.shieldDeleteTagTitle to strings.shieldDeleteTagConfirm.format(pendingDelete.tag.name)
            is DeleteTarget.User -> strings.shieldDeleteUserTitle to strings.shieldDeleteUserConfirm.format(pendingDelete.user.name)
            is DeleteTarget.Illust -> strings.shieldDeleteIllustTitle to strings.shieldDeleteIllustConfirm.format(pendingDelete.illust.name)
            null -> "" to ""
        }
        ConfirmDialog(
            show = showDeleteDialog && deleteTarget != null,
            title = title,
            summary = summary,
            confirmText = if (isDeleting) strings.btnDeleting else strings.btnDelete,
            inProgress = isDeleting,
            dismissibleWhileInProgress = true,
            destructive = true,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                val target = deleteTarget ?: return@ConfirmDialog
                showDeleteDialog = false
                coroutineScope.launch {
                    isDeleting = true
                    try {
                        val result = suspendRunCatchingNonCancel {
                            when (target) {
                                is DeleteTarget.Tag -> banRepository.deleteBanTag(target.tag.id)
                                is DeleteTarget.User -> banRepository.deleteBanUser(target.user.id)
                                is DeleteTarget.Illust -> banRepository.deleteBanIllust(target.illust.id)
                            }
                        }
                        result.onSuccess {
                            settingsRepository.notifyFilterChanged()
                            shieldState.refresh()
                        }.onFailure { e ->
                            Napier.e("删除屏蔽项失败", e)
                            toastSink(actionFailureToast(strings.btnDelete, e, strings))
                        }
                    } finally {
                        isDeleting = false
                    }
                }
            },
        )
    }
}

/**
 * 通用 chip 流式布局：按给定标签函数展示列表项，点击触发回调。
 */
@Composable
private fun <T> ChipFlowRow(
    items: List<T>,
    label: (T) -> String,
    onClick: (T) -> Unit,
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            Chip(
                name = label(item),
                onClick = { onClick(item) },
            )
        }
    }
}

/**
 * 通用 chip：使用次要按钮样式，点击触发删除确认。
 */
@Composable
private fun Chip(
    name: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(),
        minHeight = 32.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = name,
            style = MiuixTheme.textStyles.footnote2,
        )
    }
}
