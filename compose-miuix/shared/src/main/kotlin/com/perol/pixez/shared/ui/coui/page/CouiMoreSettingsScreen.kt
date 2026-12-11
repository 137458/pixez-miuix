package com.perol.pixez.shared.ui.coui.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.perol.pixez.shared.platform.openDefaultAppSettings
import com.perol.pixez.shared.ui.LocalBoardRepository
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsGroup
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiValueRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.containerTransitionBounds
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier

/**
 * COUI「更多设置」页：与 MIUIX 版本保持相同的低频入口收纳，
 * 分组为外观与体验、系统与数据、关于（公告板非空时显示）。
 */
@Composable
internal fun CouiMoreSettingsScreen(
    onBack: () -> Unit,
    onCopyTextSettingClick: () -> Unit,
    onWelcomePageSettingClick: () -> Unit,
    onGuideClick: () -> Unit,
    onWidgetRecommendSettingClick: () -> Unit,
    onDataExportClick: () -> Unit,
    onBoardClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val boardRepository = LocalBoardRepository.current
    var boardList by remember(boardRepository) { mutableStateOf(boardRepository.cachedBoardList) }
    LaunchedEffect(boardRepository) {
        boardList = suspendRunCatchingNonCancel { boardRepository.loadBoardList() }
            .onFailure { Napier.w(tag = "BoardList", throwable = it) { "加载公告板列表失败(CouiMoreSettingsScreen)" } }
            .getOrNull()
    }

    CouiSettingsScaffold(
        title = strings.settingMoreTitle,
        onBack = onBack,
    ) {
        item(key = "coui_more_settings_appearance", contentType = "section") {
            CouiSettingsGroup(title = strings.settingSectionAppearance) {
                CouiValueRow(
                    title = strings.settingShareFormat,
                    summary = strings.settingShareFormatSummary,
                    onClick = onCopyTextSettingClick,
                    modifier = Modifier.containerTransitionBounds(Config.CopyTextSetting),
                )
                CouiRowDivider()
                CouiValueRow(
                    title = strings.settingWelcomePage,
                    summary = strings.settingWelcomePageSummary,
                    onClick = onWelcomePageSettingClick,
                    modifier = Modifier.containerTransitionBounds(Config.WelcomePageSetting),
                )
                CouiRowDivider()
                CouiValueRow(
                    title = strings.settingGuideWizard,
                    summary = strings.settingGuideWizardSummary,
                    onClick = onGuideClick,
                )
                CouiRowDivider()
                CouiValueRow(
                    title = strings.settingWidgetRecommend,
                    summary = strings.settingWidgetRecommendSummary,
                    onClick = onWidgetRecommendSettingClick,
                    modifier = Modifier.containerTransitionBounds(Config.WidgetRecommendSetting),
                )
            }
        }

        item(key = "coui_more_settings_system", contentType = "section") {
            CouiSettingsGroup(title = strings.settingSectionSystemNetwork) {
                CouiValueRow(
                    title = strings.platformSettingDefaultOpenLinks,
                    summary = strings.platformSettingDefaultOpenLinksSummary,
                    onClick = { openDefaultAppSettings() },
                )
                CouiRowDivider()
                CouiValueRow(
                    title = strings.settingDataExport,
                    summary = strings.settingDataExportSummary,
                    onClick = onDataExportClick,
                    modifier = Modifier.containerTransitionBounds(Config.DataExport),
                )
            }
        }

        if (!boardList.isNullOrEmpty()) {
            item(key = "coui_more_settings_about", contentType = "section") {
                CouiSettingsGroup(title = strings.settingSectionAbout) {
                    CouiValueRow(
                        title = strings.settingBoard,
                        summary = strings.settingBoardSummary,
                        onClick = onBoardClick,
                        modifier = Modifier.containerTransitionBounds(Config.Board),
                    )
                }
            }
        }
    }
}
