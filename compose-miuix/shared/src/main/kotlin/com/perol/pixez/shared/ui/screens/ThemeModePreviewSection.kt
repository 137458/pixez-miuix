package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.theme.AppThemeSettings
import com.perol.pixez.shared.ui.theme.resolveAppThemeSpec
import com.perol.pixez.shared.ui.theme.toThemeController
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 主题模式选择解析状态。
 *
 * @param isSystem 是否跟随系统明暗设置。
 * @param resolvedDark 当前生效是否为深色外观。
 */
internal data class ThemeModeSelectionState(
    val isSystem: Boolean,
    val resolvedDark: Boolean,
)

/**
 * 主题预览卡片插画色板（跟随当前主题配置实时派生）。
 */
internal data class ThemeIllustrationPalette(
    val background: Color,
    val accentPanel: Color,
    val accentLines: Color,
    val secondaryPanel: Color,
    val secondaryLinePrimary: Color,
    val secondaryLineSecondary: Color,
    val border: Color,
)

/** 解析当前 `themeMode`（0 跟随系统 / 1 浅色 / 2 深色）在预览卡片与开关上的选中状态。 */
internal fun resolveThemeModeSelection(
    themeMode: Int,
    systemInDarkTheme: Boolean,
): ThemeModeSelectionState = when (themeMode) {
    1 -> ThemeModeSelectionState(isSystem = false, resolvedDark = false)
    2 -> ThemeModeSelectionState(isSystem = false, resolvedDark = true)
    else -> ThemeModeSelectionState(isSystem = true, resolvedDark = systemInDarkTheme)
}

/** 点击浅色/深色预览卡片后写入的 `themeMode`。 */
internal fun themeModeAfterPreviewCardClick(dark: Boolean): Int = if (dark) 2 else 1

/** 切换「跟随系统」开关后写入的 `themeMode`（关闭时锁定当前已解析的明暗状态）。 */
internal fun themeModeAfterFollowSystemToggle(
    followSystem: Boolean,
    currentResolvedDark: Boolean,
): Int = when {
    followSystem -> 0
    currentResolvedDark -> 2
    else -> 1
}

/**
 * 从当前解析的 MIUIX [Colors] 映射预览插画色板。
 *
 * - 第一张卡片始终采用 `primaryContainer` / `onPrimaryContainer`，以便同时直观反映种子色与 Monet 调色板风格；
 * - AMOLED 纯黑模式下 `surfaceContainer` 与 `background` 同为纯黑，次级卡片自动回退至 `surfaceContainerHigh` 保持边界清晰。
 */
internal fun resolveThemeIllustrationPalette(
    colors: Colors,
    isMonetPalette: Boolean,
): ThemeIllustrationPalette {
    val accentPanel = colors.primaryContainer
    val accentLines = colors.onPrimaryContainer.copy(alpha = if (isMonetPalette) 0.78f else 0.88f)
    val secondaryPanel = if (colors.surfaceContainer == colors.background) {
        colors.surfaceContainerHigh
    } else {
        colors.surfaceContainer
    }
    return ThemeIllustrationPalette(
        background = colors.background,
        accentPanel = accentPanel,
        accentLines = accentLines,
        secondaryPanel = secondaryPanel,
        secondaryLinePrimary = colors.onSurfaceContainer.copy(alpha = 0.72f),
        secondaryLineSecondary = colors.onSurfaceContainer.copy(alpha = 0.36f),
        border = colors.outline.copy(alpha = 0.45f),
    )
}

/**
 * MIUIX 官方样式主题明暗双卡片预览区（浅色 / 深色）。
 */
@Composable
internal fun ThemeModePreviewRow(
    settings: AppThemeSettings,
    resolvedDark: Boolean,
    isWideScreen: Boolean,
    lightLabel: String,
    darkLabel: String,
    onSelectDarkMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lightPreviewSpec = remember(
        settings.isAmoled,
        settings.useDynamicColor,
        settings.seedColor,
        settings.paletteStyle,
        settings.colorSpec,
    ) {
        resolveAppThemeSpec(settings.copy(themeMode = 1), systemInDarkTheme = false)
    }
    val darkPreviewSpec = remember(
        settings.isAmoled,
        settings.useDynamicColor,
        settings.seedColor,
        settings.paletteStyle,
        settings.colorSpec,
    ) {
        resolveAppThemeSpec(settings.copy(themeMode = 2), systemInDarkTheme = true)
    }
    val lightController = remember(lightPreviewSpec) { lightPreviewSpec.toThemeController() }
    val darkController = remember(darkPreviewSpec) { darkPreviewSpec.toThemeController() }
    val lightColors = lightController.currentColors()
    val darkColors = darkController.currentColors()

    val lightPalette = resolveThemeIllustrationPalette(
        colors = lightColors,
        isMonetPalette = lightPreviewSpec.colorSchemeMode == ColorSchemeMode.MonetLight,
    )
    val darkPalette = resolveThemeIllustrationPalette(
        colors = darkColors,
        isMonetPalette = darkPreviewSpec.colorSchemeMode == ColorSchemeMode.MonetDark,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ThemeModePreviewCard(
            title = lightLabel,
            palette = lightPalette,
            wide = isWideScreen,
            isSelected = !resolvedDark,
            onClick = { onSelectDarkMode(false) },
            modifier = Modifier.weight(1f),
        )
        ThemeModePreviewCard(
            title = darkLabel,
            palette = darkPalette,
            wide = isWideScreen,
            isSelected = resolvedDark,
            onClick = { onSelectDarkMode(true) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ThemeModePreviewCard(
    title: String,
    palette: ThemeIllustrationPalette,
    wide: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = isSelected
        },
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleBorder(
                    width = 3.dp,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else Color.Transparent,
                    cornerRadius = 26.dp,
                )
                .padding(6.dp),
        ) {
            ThemeModeIllustration(
                palette = palette,
                wide = wide,
            )
        }
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThemeModeIllustration(
    palette: ThemeIllustrationPalette,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(if (wide) 2f else 1f)
            .squircleClip(20.dp)
            .squircleBorder(
                width = 1.dp,
                color = palette.border,
                cornerRadius = 20.dp,
            )
            .drawWithCache {
                onDrawBehind {
                    drawRect(color = palette.background)
                    val illustrationWidth = size.width * if (wide) 0.7f else 1f
                    val start = (size.width - illustrationWidth) / 2f
                    val unitX = illustrationWidth / 680f
                    val unitY = size.height / 680f
                    val cornerUnit = minOf(unitX, unitY)
                    val panelSize = Size(584f * unitX, 176f * unitY)
                    val panelCorner = CornerRadius(44f * cornerUnit)
                    val lineCorner = CornerRadius(12f * cornerUnit)
                    val lineH = 24f * unitY

                    for (i in ThemeIllustrationRowTops.indices) {
                        val top = ThemeIllustrationRowTops[i]
                        val panelColor = if (i == 0) palette.accentPanel else palette.secondaryPanel
                        drawRoundRect(
                            color = panelColor,
                            topLeft = Offset(start + 48f * unitX, top * unitY),
                            size = panelSize,
                            cornerRadius = panelCorner,
                        )
                        for (j in ThemeIllustrationLineOffsets.indices) {
                            val lineWidth = ThemeIllustrationLineWidths[j] * unitX
                            val lineX = if (isRtl) {
                                start + illustrationWidth - 112f * unitX - lineWidth
                            } else {
                                start + 112f * unitX
                            }
                            val lineColor = when {
                                i == 0 && j == 0 -> palette.accentLines
                                i == 0 -> palette.accentLines.copy(alpha = palette.accentLines.alpha * 0.65f)
                                j == 0 -> palette.secondaryLinePrimary
                                else -> palette.secondaryLineSecondary
                            }
                            drawRoundRect(
                                color = lineColor,
                                topLeft = Offset(lineX, (top + ThemeIllustrationLineOffsets[j]) * unitY),
                                size = Size(lineWidth, lineH),
                                cornerRadius = lineCorner,
                            )
                        }
                    }
                }
            },
    )
}

private val ThemeIllustrationRowTops = floatArrayOf(148f, 356f)
private val ThemeIllustrationLineOffsets = floatArrayOf(52f, 100f)
private val ThemeIllustrationLineWidths = floatArrayOf(460f, 312f)
