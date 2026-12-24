package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.utils.insertTextAtSelection
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.perol.pixez.shared.ui.AppConstants
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.foundation.background

/**
 * 分享格式设置页：编辑复制到剪贴板时的作品信息模板。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun CopyTextSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current

    // 使用 TextFieldState 跟踪光标/选区，对齐 MIUIX 0.9.5 state-based API。
    val textFieldState = rememberTextFieldState(initialText = settingsRepository.copyInfoText)

    val placeholderChips = remember(strings) {
        listOf(
            PlaceholderChip(label = strings.copyTextChipTitle, text = "{title}"),
            PlaceholderChip(label = strings.copyTextChipIllustId, text = "{illust_id}"),
            PlaceholderChip(label = strings.copyTextChipUserId, text = "{user_id}"),
            PlaceholderChip(label = strings.copyTextChipUserName, text = "{user_name}"),
            PlaceholderChip(label = strings.copyTextChipTags, text = "{tags}"),
            PlaceholderChip(
                label = strings.copyTextChipArtworkUrl,
                text = AppConstants.Share.ARTWORK_URL_PLACEHOLDER,
            ),
            PlaceholderChip(
                label = strings.copyTextChipUserUrl,
                text = AppConstants.Share.USER_URL_PLACEHOLDER,
            ),
        )
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.copyTextFormatTitle,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        actions = {
            // 重置为默认模板。
            GlassIconButton(
                onClick = {
                    textFieldState.setTextAndPlaceCursorAtEnd(DEFAULT_COPY_TEXT_FORMAT)
                }
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = strings.copyTextFormatReset,
                )
            }
            // 保存并返回。
            GlassIconButton(
                onClick = {
                    settingsRepository.copyInfoText = textFieldState.text.toString()
                    onBack()
                }
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok), // 保存：MIUIX 无 Save，用 Ok 语义最接近
                    contentDescription = strings.complete,
                )
            }
        },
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
                    top.yukonga.miuix.kmp.basic.SmallTitle(text = strings.copyTextFormatSectionTemplate)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        TextField(
                            state = textFieldState,
                            label = strings.copyTextFormatLabel,
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 10),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }
                }
                item {
                    top.yukonga.miuix.kmp.basic.SmallTitle(text = strings.copyTextFormatSectionChips)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            placeholderChips.forEach { chip ->
                                InsertChip(
                                    label = chip.label,
                                    onClick = {
                                        textFieldState.edit {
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
                    }
                }
            }
        }
    }
}

/**
 * 占位符 chip 数据：展示文案与插入文本。
 */
private data class PlaceholderChip(
    val label: String,
    val text: String,
)

/**
 * 占位符 chip：点击后在文本框当前光标/选区处插入对应文本。
 */
@Composable
private fun InsertChip(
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
            style = MiuixTheme.textStyles.footnote2,
        )
    }
}

/**
 * 默认分享格式模板，与原 Flutter 版保持一致。
 */
internal const val DEFAULT_COPY_TEXT_FORMAT = SettingsRepository.DEFAULT_COPY_TEXT_FORMAT

