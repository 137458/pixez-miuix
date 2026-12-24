package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.network.PixivHosts
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.AppConstants
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior

/**
 * 桌面小组件推荐类型与图源设置页：
 * 支持独立配置小组件展示的内容来源（推荐、日榜、周榜、月榜、最新、关注等）以及独立的图片 CDN 代理源。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun WidgetRecommendSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    // 页面状态：从 SettingsRepository 读取当前小组件推荐类型与独立图源。
    var selectedType by remember { mutableStateOf(settingsRepository.widgetIllustType) }
    var selectedPictureSource by remember { mutableStateOf(settingsRepository.widgetPictureSource) }

    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val widgetFeedOptions = remember(strings) {
        listOf(
            WidgetIllustOption(type = "recom", label = strings.tabRecommend),
            WidgetIllustOption(type = "day", label = strings.rankingDay),
            WidgetIllustOption(type = "week", label = strings.rankingWeek),
            WidgetIllustOption(type = "month", label = strings.rankingMonth),
            WidgetIllustOption(type = "day_male", label = strings.rankingDayMale),
            WidgetIllustOption(type = "day_female", label = strings.rankingDayFemale),
            WidgetIllustOption(type = "follow_illust", label = strings.tabNew),
        )
    }

    val widgetPictureSourceOptions = remember(strings) {
        listOf(
            WidgetPictureSourceOption(source = "", label = strings.settingWidgetPictureSourceFollowGlobal),
            WidgetPictureSourceOption(source = PixivHosts.HOST_PXIMG, label = strings.settingWidgetPictureSourceOfficial),
            WidgetPictureSourceOption(source = PixivHosts.HOST_PIXIV_RE, label = strings.settingWidgetPictureSourceMirror),
        )
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingWidgetRecommend,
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
                // ── 1. 内容推荐类型 ──
                item {
                    SmallTitle(text = strings.settingWidgetFeedSection)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        widgetFeedOptions.forEach { option ->
                            val isSelected = when (option.type) {
                                "day" -> selectedType == "day" || selectedType == "rank"
                                else -> selectedType == option.type
                            }
                            RadioButtonPreference(
                                title = option.label,
                                selected = isSelected,
                                onClick = {
                                    selectedType = option.type
                                    settingsRepository.widgetIllustType = option.type
                                },
                            )
                        }
                    }
                }

                // ── 2. 小组件图片代理源 ──
                item {
                    SmallTitle(text = strings.settingWidgetPictureSourceSection)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        widgetPictureSourceOptions.forEach { option ->
                            RadioButtonPreference(
                                title = option.label,
                                selected = selectedPictureSource == option.source,
                                onClick = {
                                    selectedPictureSource = option.source
                                    settingsRepository.widgetPictureSource = option.source
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 小组件推荐选项数据。
 */
private data class WidgetIllustOption(
    val type: String,
    val label: String,
)

/**
 * 小组件图片源选项数据。
 */
private data class WidgetPictureSourceOption(
    val source: String,
    val label: String,
)
