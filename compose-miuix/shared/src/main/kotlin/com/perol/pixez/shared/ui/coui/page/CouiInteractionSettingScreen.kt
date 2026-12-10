package com.perol.pixez.shared.ui.coui.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.system.SystemCardTransitionPreferenceOptions
import com.perol.pixez.shared.ui.navigation.animation.system.SystemIllustCardTransition
import com.perol.pixez.shared.ui.navigation.animation.system.findComponentActivity
import com.perol.pixez.shared.ui.navigation.animation.system.label
import com.perol.pixez.shared.ui.navigation.animation.system.resolveSystemCardTransitionSummary

/**
 * COUI 交互设置页：设置骨架 + 开关分组卡片。
 *
 * COUI 皮肤仅运行在 Android，保留滑动切换作品与双击返回退出两项；
 * 桌面专属的关闭到托盘、开机自启与快捷键速查不在本皮肤范围。
 */
@Composable
internal fun CouiInteractionSettingScreen(
    onBack: () -> Unit,
) {
    val settingsRepository = LocalSettingsRepository.current
    val strings = LocalStrings.current
    var isReturnAgainToExit by remember { mutableStateOf(settingsRepository.isReturnAgainToExit) }
    var swipeChangeArtwork by remember { mutableStateOf(settingsRepository.swipeChangeArtwork) }
    var longPressSaveConfirm by remember { mutableStateOf(settingsRepository.longPressSaveConfirm) }
    var systemCardPreference by remember { mutableStateOf(settingsRepository.systemCardTransitionPreference) }
    // 欢迎页选择从独立二级页并入交互设置：与启动/返回行为同属交互习惯。
    var welcomePageType by remember { mutableStateOf(settingsRepository.welcomePageType) }
    val welcomePageValues = remember {
        listOf("home", "rank", "quick_view", "spotlight", "search", "setting")
    }
    val welcomePageOptions = remember(strings) {
        listOf(
            strings.tabRecommend,
            strings.tabRanking,
            strings.tabNew,
            strings.tabSpotlight,
            strings.tabSearch,
            strings.tabSettings,
        )
    }
    val welcomePageSelectedIndex = welcomePageValues.indexOf(welcomePageType).coerceAtLeast(0)
    val hostContext = LocalContext.current
    val hostActivity = remember(hostContext) { hostContext.findComponentActivity() }
    val lastOpenedMethod by SystemIllustCardTransition.lastOpenedMethod.collectAsState()
    val probedMethod = remember(hostActivity, systemCardPreference) {
        SystemIllustCardTransition.probeMethod(hostActivity, systemCardPreference)
    }
    val systemCardOptions = remember(strings) {
        SystemCardTransitionPreferenceOptions.map { it.label(strings) }
    }
    val systemCardSelectedIndex = SystemCardTransitionPreferenceOptions.indexOf(systemCardPreference).coerceAtLeast(0)
    val systemCardSummary = resolveSystemCardTransitionSummary(
        preference = systemCardPreference,
        probedMethod = probedMethod,
        lastOpenedMethod = lastOpenedMethod,
        strings = strings,
    )

    CouiSettingsScaffold(
        title = strings.interactionSettingTitle,
        onBack = onBack,
    ) {
        item(key = "coui_interaction", contentType = "section") {
            CouiSettingSection {
                CouiToggleRow(
                    title = strings.interactionSettingSwipeChange,
                    checked = swipeChangeArtwork,
                    onCheckedChange = { checked ->
                        swipeChangeArtwork = checked
                        settingsRepository.swipeChangeArtwork = checked
                    },
                    summary = if (swipeChangeArtwork) {
                        strings.interactionSettingSwipeChangeSummaryOn
                    } else {
                        strings.interactionSettingSwipeChangeSummaryOff
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.interactionSettingDoubleBackExit,
                    checked = isReturnAgainToExit,
                    onCheckedChange = { checked ->
                        isReturnAgainToExit = checked
                        settingsRepository.isReturnAgainToExit = checked
                    },
                    summary = if (isReturnAgainToExit) {
                        strings.interactionSettingDoubleBackExitSummaryOn
                    } else {
                        strings.interactionSettingDoubleBackExitSummaryOff
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.longPressSaveConfirm,
                    checked = longPressSaveConfirm,
                    onCheckedChange = { checked ->
                        longPressSaveConfirm = checked
                        settingsRepository.longPressSaveConfirm = checked
                    },
                    summary = if (longPressSaveConfirm) {
                        strings.longPressSaveConfirmSummaryOn
                    } else {
                        strings.longPressSaveConfirmSummaryOff
                    },
                )
                CouiRowDivider()
                CouiMenuSelectRow(
                    title = strings.settingWelcomePage,
                    items = welcomePageOptions,
                    selectedIndex = welcomePageSelectedIndex,
                    onSelect = { index ->
                        val selected = welcomePageValues.getOrNull(index) ?: return@CouiMenuSelectRow
                        welcomePageType = selected
                        settingsRepository.welcomePageType = selected
                    },
                )
                CouiRowDivider()
                CouiMenuSelectRow(
                    title = strings.systemCardTransitionTitle,
                    items = systemCardOptions,
                    selectedIndex = systemCardSelectedIndex,
                    summary = systemCardSummary,
                    onSelect = { index ->
                        val selected = SystemCardTransitionPreferenceOptions.getOrNull(index) ?: return@CouiMenuSelectRow
                        systemCardPreference = selected
                        settingsRepository.systemCardTransitionPreference = selected
                    },
                )
            }
        }
    }
}
