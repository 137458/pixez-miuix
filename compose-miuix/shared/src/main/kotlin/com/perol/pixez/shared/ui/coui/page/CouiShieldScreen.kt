package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.Dialog
import com.itos.coui.dialog.InputDialog
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.actionFailureToast
import com.perol.pixez.shared.ui.coui.component.CouiActionChip
import com.perol.pixez.shared.ui.coui.component.couiDialogMaterialOrNull
import com.perol.pixez.shared.ui.coui.component.couiDialogPlacement
import com.perol.pixez.shared.ui.coui.component.couiPrimaryActionColors
import com.perol.pixez.shared.ui.coui.core.CouiRadioOptionRow
import com.perol.pixez.shared.ui.coui.core.CouiRowIndicator
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiTextButton
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.ui.coui.core.CouiValueRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.ShieldAiPreferenceLoad
import com.perol.pixez.shared.ui.state.loadShieldAiPreference
import com.perol.pixez.shared.ui.state.rememberAccountSession
import com.perol.pixez.shared.ui.state.rememberShieldBansState
import com.perol.pixez.shared.ui.LocalBanRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.LocalUserRepository
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch

/** 删除目标：标签、画师或作品。 */
private sealed class CouiShieldDeleteTarget {
    data class Tag(val tag: BanRepository.BanTag) : CouiShieldDeleteTarget()
    data class User(val user: BanRepository.BanUser) : CouiShieldDeleteTarget()
    data class Illust(val illust: BanRepository.BanIllust) : CouiShieldDeleteTarget()
}

/**
 * COUI 屏蔽设置页：折叠大标题顶栏 + 分级过滤 / AI 内容 / 标签 / 画师 / 作品五组。
 *
 * 骨架改用 [CouiSettingsScaffold]：居上限宽、overscroll、底部悬浮底栏留白与顶栏覆盖区
 * 补偿都由骨架代付，页面不再自铺底色、不加状态栏内边距、也不再二次扣底部安全区。
 * 组内开关行换 core 的 [CouiToggleRow]，跳转行换 [CouiValueRow]（副标题走 summary、
 * onClick 自动挂 Chevron），行间共用 [CouiRowDivider]；只有屏蔽项胶囊流、以及"计数 + 添加"
 * 这类复合头行是纯排版块，无对应行原语。COUI 库没有胶囊按钮与输入控件，添加按钮继续走
 * [CouiTextButton]，弹窗输入框继续走 CouiTextInput。
 *
 * 数据接线不动：屏蔽项仍由 BanRepository 全量读取后按 name 小写排序，增删后统一刷新共享状态
 * 刷新，失败经 Napier 记录并用 PixivApiErrorFormatter / actionFailureToast 转成错误提示；
 * AI 显示设置走 UserRepository，作为本页内的两个单选项就地读写。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CouiShieldScreen(
    onBack: () -> Unit,
) {
    val banRepository = LocalBanRepository.current
    val settingsRepository = LocalSettingsRepository.current
    val userRepository = LocalUserRepository.current
    val accountRepository = com.perol.pixez.shared.ui.LocalAccountRepository.current
    val coroutineScope = rememberCoroutineScope()
    val strings = LocalStrings.current
    val toastSink = LocalToastSink.current
    val accountSession = rememberAccountSession()
    val accountSessionKey = accountSession.user?.userId to accountSession.isLoggedIn

    var hIsNotAllow by remember { mutableStateOf(settingsRepository.hIsNotAllow) }
    var nsfwMask by remember { mutableStateOf(settingsRepository.nsfwMask) }
    var banAIIllust by remember { mutableStateOf(settingsRepository.banAIIllust) }
    var feedAIBadge by remember { mutableStateOf(settingsRepository.feedAIBadge) }

    // 账号级 AI 显示偏好：原独立二级页并入本页，未登录或未加载完成时不展示选项。
    var showAI by remember(accountSessionKey) { mutableStateOf<Boolean?>(null) }
    var aiLoadError by remember(accountSessionKey) { mutableStateOf<Throwable?>(null) }
    var aiLoadAttempt by remember { mutableIntStateOf(0) }
    var isUpdatingAI by remember(accountSessionKey) { mutableStateOf(false) }

    val shieldState = rememberShieldBansState(banRepository) { error ->
        Napier.e("加载屏蔽数据失败", error)
        toastSink(ToastData(PixivApiErrorFormatter.format(error, strings), ToastType.Error))
    }
    var isAddingTag by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    var showAddDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CouiShieldDeleteTarget?>(null) }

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

    CouiSettingsScaffold(
        title = strings.settingShield,
        onBack = onBack,
    ) {
        // 1. 分级与敏感内容过滤
        item(key = "coui_shield_privacy", contentType = "section") {
            CouiSettingSection(title = strings.shieldSectionContentFilter) {
                CouiToggleRow(
                    title = strings.interactionSettingHNotAllow,
                    summary = if (hIsNotAllow) {
                        strings.interactionSettingHNotAllowSummaryOn
                    } else {
                        strings.interactionSettingHNotAllowSummaryOff
                    },
                    checked = hIsNotAllow,
                    onCheckedChange = { checked ->
                        hIsNotAllow = checked
                        settingsRepository.hIsNotAllow = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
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

        // 2. AI 生成内容控制
        item(key = "coui_shield_ai", contentType = "section") {
            CouiSettingSection(title = strings.filterAi) {
                CouiToggleRow(
                    title = strings.banAIIllust,
                    summary = strings.banAIIllustSummary,
                    checked = banAIIllust,
                    onCheckedChange = { checked ->
                        banAIIllust = checked
                        settingsRepository.banAIIllust = checked
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.feedSettingAiBadge,
                    summary = if (feedAIBadge) {
                        strings.feedSettingAiBadgeSummaryOn
                    } else {
                        strings.feedSettingAiBadgeSummaryOff
                    },
                    checked = feedAIBadge,
                    onCheckedChange = { checked ->
                        feedAIBadge = checked
                        settingsRepository.feedAIBadge = checked
                    },
                )
                val currentShowAI = showAI
                val currentAiLoadError = aiLoadError
                if (currentShowAI != null) {
                    CouiRowDivider()
                    CouiRadioOptionRow(
                        title = strings.aiDisplayShow,
                        summary = strings.aiDisplayShowSummary,
                        selected = currentShowAI,
                        onClick = { changeShowAI(true) },
                        enabled = !isUpdatingAI,
                    )
                    CouiRowDivider()
                    CouiRadioOptionRow(
                        title = strings.aiDisplayHidePartial,
                        summary = strings.aiDisplayHidePartialSummary,
                        selected = !currentShowAI,
                        onClick = { changeShowAI(false) },
                        enabled = !isUpdatingAI,
                    )
                } else if (currentAiLoadError != null) {
                    CouiRowDivider()
                    CouiValueRow(
                        title = strings.loadFailed,
                        summary = PixivApiErrorFormatter.format(currentAiLoadError, strings),
                        trailingIndicator = CouiRowIndicator.None,
                        onClick = {
                            aiLoadError = null
                            aiLoadAttempt++
                        },
                    )
                }
            }
        }

        // 3. 屏蔽标签：展示、添加、删除
        item(key = "coui_shield_tags", contentType = "section") {
            CouiSettingSection(title = strings.tags) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = strings.banTagCount.format(shieldState.banTags.size),
                        kind = CouiTextKind.ItemSummary,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    CouiTextButton(
                        text = strings.btnAdd,
                        enabled = !shieldState.isLoading && !isAddingTag,
                        filled = false,
                        onClick = { showAddDialog = true },
                    )
                }
                CouiShieldChips(
                    items = shieldState.banTags,
                    label = { it.name },
                    onClick = { deleteTarget = CouiShieldDeleteTarget.Tag(it) },
                )
            }
        }

        // 4. 屏蔽画师
        item(key = "coui_shield_users", contentType = "section") {
            CouiSettingSection(title = strings.author) {
                Text(
                    text = strings.banUserCount.format(shieldState.banUsers.size),
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                CouiShieldChips(
                    items = shieldState.banUsers,
                    label = { it.name },
                    onClick = { deleteTarget = CouiShieldDeleteTarget.User(it) },
                )
            }
        }

        // 5. 屏蔽作品
        item(key = "coui_shield_illusts", contentType = "section") {
            CouiSettingSection(title = strings.shieldSectionBannedWorks) {
                Text(
                    text = strings.banIllustCount.format(shieldState.banIllusts.size),
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                CouiShieldChips(
                    items = shieldState.banIllusts,
                    label = { it.name },
                    onClick = { deleteTarget = CouiShieldDeleteTarget.Illust(it) },
                )
            }
        }
    }

    CouiAddBanTagDialog(
        visible = showAddDialog,
        isAdding = isAddingTag,
            onDismiss = { if (!isAddingTag) showAddDialog = false },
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

    var lastDeleteTarget by remember { mutableStateOf<CouiShieldDeleteTarget?>(null) }
    if (deleteTarget != null) lastDeleteTarget = deleteTarget
    val target = deleteTarget ?: lastDeleteTarget
    if (target != null) {
        val (title, summary) = when (target) {
            is CouiShieldDeleteTarget.Tag ->
                strings.shieldDeleteTagTitle to strings.shieldDeleteTagConfirm.format(target.tag.name)

            is CouiShieldDeleteTarget.User ->
                strings.shieldDeleteUserTitle to strings.shieldDeleteUserConfirm.format(target.user.name)

            is CouiShieldDeleteTarget.Illust ->
                strings.shieldDeleteIllustTitle to strings.shieldDeleteIllustConfirm.format(target.illust.name)
        }
        val deleting = isDeleting
        Dialog(
            onDismissRequest = { if (!deleting) deleteTarget = null },
            visible = deleteTarget != null,
            material = couiDialogMaterialOrNull(),
            title = title,
            message = summary,
            placement = couiDialogPlacement(),
            confirmAction = CouiDialogAction(
                text = if (deleting) strings.btnDeleting else strings.btnDelete,
                enabled = !deleting,
                style = CouiDialogActionStyle.Primary,
                colors = couiPrimaryActionColors(danger = true),
                onClick = {
                    val activeTarget = deleteTarget ?: return@CouiDialogAction
                    deleteTarget = null
                    coroutineScope.launch {
                        isDeleting = true
                        try {
                            suspendRunCatchingNonCancel {
                                when (activeTarget) {
                                    is CouiShieldDeleteTarget.Tag -> banRepository.deleteBanTag(activeTarget.tag.id)
                                    is CouiShieldDeleteTarget.User -> banRepository.deleteBanUser(activeTarget.user.id)
                                    is CouiShieldDeleteTarget.Illust -> banRepository.deleteBanIllust(activeTarget.illust.id)
                                }
                            }.onSuccess {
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
            ),
            dismissAction = CouiDialogAction(
                text = strings.cancel,
                onClick = { if (!deleting) deleteTarget = null },
            ),
        )
    }
}

/** 屏蔽项胶囊流式布局：点击触发删除确认。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> CouiShieldChips(
    items: List<T>,
    label: (T) -> String,
    onClick: (T) -> Unit,
) {
    if (items.isEmpty()) return
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            CouiActionChip(
                text = label(item),
                onClick = { onClick(item) },
            )
        }
    }
}

/** 添加屏蔽标签弹窗：采用 COUI 原生 [InputDialog] 承载输入与清除操作。 */
@Composable
private fun CouiAddBanTagDialog(
    visible: Boolean,
    isAdding: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val strings = LocalStrings.current
    val tagState = rememberTextFieldState()
    LaunchedEffect(visible) {
        if (visible) tagState.clearText()
    }

    InputDialog(
        state = tagState,
        onDismissRequest = { if (!isAdding) onDismiss() },
        visible = visible,
        material = couiDialogMaterialOrNull(),
        title = strings.shieldAddTagTitle,
        message = strings.shieldAddTagSummary,
        placeholder = strings.tags,
        clearContentDescription = strings.actionClear,
        placement = couiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = if (isAdding) strings.btnAdding else strings.btnAdd,
            enabled = !isAdding,
            style = CouiDialogActionStyle.Primary,
            colors = couiPrimaryActionColors(),
            onClick = {
                val trimmed = tagState.text.toString().trim()
                if (trimmed.isNotBlank()) onConfirm(trimmed)
            },
        ),
        dismissAction = CouiDialogAction(
            text = strings.cancel,
            onClick = { if (!isAdding) onDismiss() },
        ),
    )
}
