package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.Dialog
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.coui.component.couiDialogMaterialOrNull
import com.perol.pixez.shared.ui.coui.component.couiDialogPlacement
import com.perol.pixez.shared.ui.coui.component.couiPrimaryActionColors
import com.perol.pixez.shared.ui.coui.core.CouiItemSummary
import com.perol.pixez.shared.ui.coui.core.CouiItemTitle
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiSettingsGroup
import com.perol.pixez.shared.ui.coui.core.CouiSettingsScaffold
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.screens.parseHexColor
import com.perol.pixez.shared.ui.skin.UiSkin
import com.perol.pixez.shared.ui.theme.label
import com.perol.pixez.shared.ui.theme.resolveColorSpecUiState

/**
 * COUI 主题设置页：设置骨架 + 官方 Group 卡片（主题模式 / 皮肤 / 显示 / 种子色）。
 *
 * 展示的主题选项与 MIUIX 版一致（主题模式 / 皮肤 / 显示 / 种子色）。
 */
@Composable
internal fun CouiThemeSettingScreen(
    onBack: () -> Unit,
) {
    val settingsRepository = LocalSettingsRepository.current
    val strings = LocalStrings.current

    var themeMode by remember { mutableStateOf(settingsRepository.themeMode) }
    var isAmoled by remember { mutableStateOf(settingsRepository.isAmoled) }
    var useDynamicColor by remember { mutableStateOf(settingsRepository.useDynamicColor) }
    var seedColor by remember { mutableStateOf(settingsRepository.seedColor ?: 0xFF2196F3.toInt()) }
    var paletteStyle by remember { mutableStateOf(settingsRepository.themePalettePreference) }
    var colorSpec by remember { mutableStateOf(settingsRepository.themeColorSpecPreference) }
    var uiSkinIndex by remember { mutableStateOf(settingsRepository.uiSkinIndex) }

    var showColorPicker by rememberSaveable { mutableStateOf(false) }

    val themeModeOptions = remember(strings) {
        listOf(strings.themeModeSystem, strings.themeModeLight, strings.themeModeDark)
    }
    val skinOptions = remember(strings) {
        listOf(
            UiSkin.HYPEROS.storageIndex to strings.skinHyperOs,
            UiSkin.COLOROS.storageIndex to strings.skinColorOs,
        )
    }
    val paletteOptions = remember(strings) {
        ThemePalettePreference.entries.map { it.label(strings) }
    }
    val specOptions = remember(strings) {
        ThemeColorSpecPreference.entries.map { it.label(strings) }
    }

    CouiSettingsScaffold(
        title = strings.settingTheme,
        onBack = onBack,
    ) {
        item(key = "coui_theme_mode", contentType = "section") {
            CouiSettingSection {
                CouiMenuSelectRow(
                    title = strings.themeModeRowTitle,
                    items = themeModeOptions,
                    selectedIndex = themeMode.coerceIn(0, themeModeOptions.lastIndex),
                    onSelect = { index ->
                        themeMode = index
                        settingsRepository.themeMode = index
                    },
                )
            }
        }

        item(key = "coui_theme_skin", contentType = "section") {
            // 皮肤说明是官方 Group 的 footer 槽位：放在卡片下方，缩进与分组标题一致。
            CouiSettingsGroup(
                footer = strings.settingUiSkinSummary,
            ) {
                CouiMenuSelectRow(
                    title = strings.settingUiSkin,
                    items = skinOptions.map { it.second },
                    selectedIndex = skinOptions.indexOfFirst { it.first == uiSkinIndex }.coerceAtLeast(0),
                    onSelect = { index ->
                        val selectedSkin = skinOptions.getOrNull(index)?.first ?: return@CouiMenuSelectRow
                        uiSkinIndex = selectedSkin
                        settingsRepository.uiSkinIndex = selectedSkin
                    },
                )
            }
        }

        item(key = "coui_theme_layout", contentType = "section") {
            CouiSettingSection(title = strings.themeSectionColorOptions) {
                CouiToggleRow(
                    title = strings.themeAmoled,
                    summary = strings.themeAmoledSummary,
                    checked = isAmoled,
                    onCheckedChange = {
                        isAmoled = it
                        settingsRepository.isAmoled = it
                    },
                )
                CouiRowDivider()
                CouiToggleRow(
                    title = strings.themeDynamicColor,
                    summary = if (useDynamicColor) {
                        strings.themeDynamicColorSummaryOn
                    } else {
                        strings.themeDynamicColorSummaryOff
                    },
                    checked = useDynamicColor,
                    onCheckedChange = {
                        useDynamicColor = it
                        settingsRepository.useDynamicColor = it
                    },
                )
                CouiRowDivider()
                CouiMenuSelectRow(
                    title = strings.themePaletteStyle,
                    summary = strings.themePaletteStyleSummary,
                    items = paletteOptions,
                    selectedIndex = ThemePalettePreference.entries.indexOf(paletteStyle).coerceAtLeast(0),
                    onSelect = { index ->
                        val selected = ThemePalettePreference.entries.getOrNull(index)
                            ?: return@CouiMenuSelectRow
                        paletteStyle = selected
                        settingsRepository.themePalettePreference = selected
                    },
                )
                CouiRowDivider()
                val specUiState = resolveColorSpecUiState(paletteStyle, colorSpec, strings)
                CouiMenuSelectRow(
                    title = strings.themeColorSpec,
                    summary = specUiState.summary,
                    items = specOptions,
                    selectedIndex = if (specUiState.showValue) specUiState.selectedIndex else -1,
                    enabled = specUiState.selectable,
                    onSelect = { index ->
                        val selected = ThemeColorSpecPreference.entries.getOrNull(index)
                            ?: return@CouiMenuSelectRow
                        colorSpec = selected
                        settingsRepository.themeColorSpecPreference = selected
                    },
                )
            }
        }

        if (!useDynamicColor) {
            item(key = "coui_theme_seed", contentType = "section") {
                CouiSettingSection {
                    CouiSeedColorRow(
                        color = seedColor,
                        onClick = { showColorPicker = true },
                    )
                }
            }
        }
    }

    if (showColorPicker) {
        CouiSeedColorDialog(
            currentColor = seedColor,
            onDismiss = { showColorPicker = false },
            onColorSelected = { selectedColor ->
                seedColor = selectedColor
                settingsRepository.seedColor = selectedColor
                showColorPicker = false
            },
        )
    }
}

/** 种子色行：官方 Item 版式，尾部为当前色块。 */
@Composable
private fun CouiSeedColorRow(
    color: Int,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    Item(
        onClick = onClick,
        title = { CouiItemTitle(text = strings.dialogPickSeedColor) },
        summary = { CouiItemSummary(text = strings.dialogPickSeedColorSummary) },
        trailing = {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(color))
                    .border(
                        width = 1.dp,
                        color = scheme.onSurfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                    ),
            )
        },
    )
}

/**
 * 种子色弹窗：COUI 无连续拾色器，用预设色板 + 自定义 HEX 提供等价取色能力。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CouiSeedColorDialog(
    currentColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit,
) {
    val strings = LocalStrings.current
    val toastSink = LocalToastSink.current

    // 预设颜色，对齐 Flutter 版 ColorPickPage.skinList。
    val presetColors = listOf(
        0xFF00BCD4.toInt() to strings.themePresetCyan,
        0xFFE91E63.toInt() to strings.themePresetPink,
        0xFF4CAF50.toInt() to strings.themePresetGreen,
        0xFF795548.toInt() to strings.themePresetBrown,
        0xFF9C27B0.toInt() to strings.themePresetPurple,
        0xFF2196F3.toInt() to strings.themePresetBlue,
        0xFFFB7299.toInt() to strings.themePresetBilibiliPink,
    )

    var selectedColor by remember { mutableStateOf(Color(currentColor)) }
    var customHex by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        visible = true,
        material = couiDialogMaterialOrNull(),
        title = strings.dialogPickSeedColor,
        message = strings.dialogPickSeedColorSummary,
        placement = couiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = strings.confirm,
            style = CouiDialogActionStyle.Primary,
            colors = couiPrimaryActionColors(),
            onClick = {
                if (customHex.isNotBlank()) {
                    val parsed = parseHexColor(customHex)
                    if (parsed != null) {
                        onColorSelected(parsed)
                    } else {
                        toastSink(ToastData(strings.themeColorFormatError, ToastType.Error))
                    }
                } else {
                    onColorSelected(selectedColor.copy(alpha = 1f).toArgb())
                }
            },
        ),
        dismissAction = CouiDialogAction(
            text = strings.cancel,
            onClick = onDismiss,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 4,
            ) {
                presetColors.forEach { (color, name) ->
                    CouiColorPresetItem(
                        color = color,
                        name = name,
                        selected = color == selectedColor.copy(alpha = 1f).toArgb(),
                        onClick = {
                            selectedColor = Color(color)
                            customHex = ""
                        },
                    )
                }
            }
            CouiHexInputField(
                value = customHex,
                placeholder = strings.themeDialogCustomColorLabel,
                onValueChange = { hex ->
                    customHex = hex
                    val parsed = parseHexColor(hex)
                    if (parsed != null) {
                        selectedColor = Color(parsed)
                    }
                },
            )
        }
    }
}

/** 预设颜色项：色块 + 名称，选中态用强调色描边。 */
@Composable
private fun CouiColorPresetItem(
    color: Int,
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = CouiTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(color))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) scheme.accent else scheme.onSurfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                ),
        )
        Text(
            text = name,
            kind = CouiTextKind.ItemSummary,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** HEX 输入框：COUI 容器底色 + 胶囊圆角。 */
@Composable
private fun CouiHexInputField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    val scheme = CouiTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.container)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                kind = CouiTextKind.ItemSummary,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = LocalCouiTextStyle.current.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.accent),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
