package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.platform.openDefaultAppSettings
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalBoardRepository
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.containerTransitionBounds
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「更多设置」页：收纳设置主页中的低频入口，保持主页只保留常用项。
 *
 * 分组：外观与体验（分享格式、欢迎页、启动引导向导、小部件推荐类型）、
 * 系统与数据（默认打开链接、数据导出）、关于（公告板，列表非空时显示）。
 */
@Composable
fun MoreSettingsScreen(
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
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    // 公告入口仅在远端公告列表非空时显示，与设置主页的判断口径一致。
    var boardList by remember(boardRepository) { mutableStateOf(boardRepository.cachedBoardList) }
    LaunchedEffect(boardRepository) {
        boardList = suspendRunCatchingNonCancel { boardRepository.loadBoardList() }
            .onFailure { Napier.w(tag = "BoardList", throwable = it) { "加载公告板列表失败(MoreSettingsScreen)" } }
            .getOrNull()
    }

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingMoreTitle,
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
                item(key = "more_settings_appearance", contentType = "section") {
                    SmallTitle(text = strings.settingSectionAppearance)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(
                            title = strings.settingShareFormat,
                            summary = strings.settingShareFormatSummary,
                            onClick = onCopyTextSettingClick,
                            modifier = Modifier.containerTransitionBounds(Config.CopyTextSetting),
                        )
                        ArrowPreference(
                            title = strings.settingWelcomePage,
                            summary = strings.settingWelcomePageSummary,
                            onClick = onWelcomePageSettingClick,
                            modifier = Modifier.containerTransitionBounds(Config.WelcomePageSetting),
                        )
                        ArrowPreference(
                            title = strings.settingGuideWizard,
                            summary = strings.settingGuideWizardSummary,
                            onClick = onGuideClick,
                        )
                        ArrowPreference(
                            title = strings.settingWidgetRecommend,
                            summary = strings.settingWidgetRecommendSummary,
                            onClick = onWidgetRecommendSettingClick,
                            modifier = Modifier.containerTransitionBounds(Config.WidgetRecommendSetting),
                        )
                    }
                }

                item(key = "more_settings_system", contentType = "section") {
                    SmallTitle(text = strings.settingSectionSystemNetwork)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        BasicComponent(
                            title = strings.platformSettingDefaultOpenLinks,
                            summary = strings.platformSettingDefaultOpenLinksSummary,
                            onClick = { openDefaultAppSettings() },
                        )
                        ArrowPreference(
                            title = strings.settingDataExport,
                            summary = strings.settingDataExportSummary,
                            onClick = onDataExportClick,
                            modifier = Modifier.containerTransitionBounds(Config.DataExport),
                        )
                    }
                }

                if (!boardList.isNullOrEmpty()) {
                    item(key = "more_settings_about", contentType = "section") {
                        SmallTitle(text = strings.settingSectionAbout)
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            ArrowPreference(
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
    }
}
