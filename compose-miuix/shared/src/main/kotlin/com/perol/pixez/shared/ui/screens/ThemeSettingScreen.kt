package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.skin.UiSkin
import com.perol.pixez.shared.ui.theme.label
import com.perol.pixez.shared.ui.theme.resolveColorSpecUiState
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.ColorSpace
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 主题设置页：切换日间/夜间模式、AMOLED 纯黑、动态取色与自定义主题色。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun ThemeSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    // 页面状态：从 SettingsRepository 读取当前主题设置，用于驱动组件显示与回写。
    var themeMode by remember { mutableStateOf(settingsRepository.themeMode) }
    var isAmoled by remember { mutableStateOf(settingsRepository.isAmoled) }
    var useDynamicColor by remember { mutableStateOf(settingsRepository.useDynamicColor) }
    var seedColor by remember { mutableStateOf(settingsRepository.seedColor ?: 0xFF2196F3.toInt()) }
    var paletteStyle by remember { mutableStateOf(settingsRepository.themePalettePreference) }
    var colorSpec by remember { mutableStateOf(settingsRepository.themeColorSpecPreference) }
    var uiSkinIndex by remember { mutableStateOf(settingsRepository.uiSkinIndex) }

    // 颜色选择对话框显示状态。
    var showColorPicker by rememberSaveable { mutableStateOf(false) }

    fun setThemeMode(mode: Int) {
        themeMode = mode
        settingsRepository.themeMode = mode
    }

    fun setIsAmoled(value: Boolean) {
        isAmoled = value
        settingsRepository.isAmoled = value
    }

    fun setUseDynamicColor(value: Boolean) {
        useDynamicColor = value
        settingsRepository.useDynamicColor = value
    }

    fun setSeedColor(value: Int) {
        seedColor = value
        settingsRepository.seedColor = value
    }

    fun setPaletteStyle(value: ThemePalettePreference) {
        paletteStyle = value
        settingsRepository.themePalettePreference = value
    }

    fun setColorSpec(value: ThemeColorSpecPreference) {
        colorSpec = value
        settingsRepository.themeColorSpecPreference = value
    }

    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingTheme,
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
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            ) {
                item {
                    top.yukonga.miuix.kmp.basic.Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        RadioButtonPreference(
                            title = strings.themeModeSystem,
                            selected = themeMode == 0,
                            onClick = { setThemeMode(0) },
                        )
                        RadioButtonPreference(
                            title = strings.themeModeLight,
                            selected = themeMode == 1,
                            onClick = { setThemeMode(1) },
                        )
                        RadioButtonPreference(
                            title = strings.themeModeDark,
                            selected = themeMode == 2,
                            onClick = { setThemeMode(2) },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.settingUiSkin)
                    top.yukonga.miuix.kmp.basic.Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        RadioButtonPreference(
                            title = strings.skinHyperOs,
                            selected = uiSkinIndex == UiSkin.HYPEROS.storageIndex,
                            onClick = {
                                uiSkinIndex = UiSkin.HYPEROS.storageIndex
                                settingsRepository.uiSkinIndex = UiSkin.HYPEROS.storageIndex
                            },
                        )
                        RadioButtonPreference(
                            title = strings.skinColorOs,
                            selected = uiSkinIndex == UiSkin.COLOROS.storageIndex,
                            onClick = {
                                uiSkinIndex = UiSkin.COLOROS.storageIndex
                                settingsRepository.uiSkinIndex = UiSkin.COLOROS.storageIndex
                            },
                        )
                    }
                }
                item {
                    Text(
                        text = strings.settingUiSkinSummary,
                        style = MiuixTheme.textStyles.footnote2,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }

                item {
                    SmallTitle(text = strings.themeSectionColorOptions)
                    top.yukonga.miuix.kmp.basic.Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        SwitchPreference(
                            title = strings.themeAmoled,
                            summary = strings.themeAmoledSummary,
                            checked = isAmoled,
                            onCheckedChange = { setIsAmoled(it) },
                        )
                        SwitchPreference(
                            title = strings.themeDynamicColor,
                            summary = if (useDynamicColor) strings.themeDynamicColorSummaryOn else strings.themeDynamicColorSummaryOff,
                            checked = useDynamicColor,
                            onCheckedChange = { setUseDynamicColor(it) },
                        )
                        val paletteLabels = remember(strings) {
                            ThemePalettePreference.entries.map { it.label(strings) }
                        }
                        GlassDropdownPreference(
                            backdrop = backdrop,
                            title = strings.themePaletteStyle,
                            summary = strings.themePaletteStyleSummary,
                            items = paletteLabels,
                            selectedIndex = ThemePalettePreference.entries.indexOf(paletteStyle).coerceAtLeast(0),
                            onSelectedIndexChange = { index ->
                                val selected = ThemePalettePreference.entries.getOrNull(index)
                                    ?: return@GlassDropdownPreference
                                setPaletteStyle(selected)
                            },
                        )
                        val specLabels = remember(strings) {
                            ThemeColorSpecPreference.entries.map { it.label(strings) }
                        }
                        val specUiState = resolveColorSpecUiState(paletteStyle, colorSpec, strings)
                        GlassDropdownPreference(
                            backdrop = backdrop,
                            title = strings.themeColorSpec,
                            summary = specUiState.summary,
                            items = specLabels,
                            selectedIndex = specUiState.selectedIndex,
                            enabled = specUiState.selectable,
                            showValue = specUiState.showValue,
                            onSelectedIndexChange = { index ->
                                val selected = ThemeColorSpecPreference.entries.getOrNull(index)
                                    ?: return@GlassDropdownPreference
                                setColorSpec(selected)
                            },
                        )
                    }
                }

                if (!useDynamicColor) {
                    item {
                        top.yukonga.miuix.kmp.basic.Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            BasicComponent(
                                title = strings.dialogPickSeedColor,
                                summary = strings.dialogPickSeedColorSummary,
                                onClick = { showColorPicker = true },
                                endActions = {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(seedColor))
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline,
                                                shape = RoundedCornerShape(6.dp),
                                            ),
                                    )
                                },
                            )
                        }
                    }
                }

            }
        }

        ColorPickerDialog(
            show = showColorPicker,
            currentColor = seedColor,
            onDismiss = { showColorPicker = false },
            onColorSelected = { selectedColor ->
                setSeedColor(selectedColor)
                showColorPicker = false
            },
        )
    }
}

/**
 * 颜色选择对话框：提供原生 ColorPicker 拾色器、预设颜色网格与自定义 HEX 输入。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPickerDialog(
    show: Boolean,
    currentColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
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

    var selectedColor by remember(show, currentColor) { mutableStateOf(Color(currentColor)) }
    var customHex by remember(show) { mutableStateOf("") }
    var usePaletteMode by rememberSaveable(show) { mutableStateOf(false) }
    var selectedColorSpaceIndex by rememberSaveable(show) { mutableStateOf(0) }
    val colorSpaces = remember {
        listOf(ColorSpace.HSV, ColorSpace.OKHSV, ColorSpace.OKLCH, ColorSpace.OKLAB)
    }
    val colorSpaceLabels = remember { listOf("HSV", "OKHSV", "OKLCH", "OKLAB") }

    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = LocalBackdrop.current,
        title = strings.dialogPickSeedColor,
        summary = strings.dialogPickSeedColorSummary,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TabRowWithContour(
                tabs = listOf(strings.themeColorPickerModeSliders, strings.themeColorPickerModePalette),
                selectedTabIndex = if (usePaletteMode) 1 else 0,
                onTabSelected = { usePaletteMode = it == 1 },
                modifier = Modifier.fillMaxWidth(),
            )

            if (usePaletteMode) {
                // 原生 MIUIX ColorPalette 网格调色盘
                ColorPalette(
                    color = selectedColor,
                    onColorChanged = { newColor ->
                        selectedColor = newColor
                        customHex = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                // 色彩空间切换：HSV / OKHSV / OKLCH / OKLAB
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.themeColorSpace,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    TabRowWithContour(
                        tabs = colorSpaceLabels,
                        selectedTabIndex = selectedColorSpaceIndex.coerceIn(0, colorSpaces.lastIndex),
                        onTabSelected = { selectedColorSpaceIndex = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 原生 MIUIX ColorPicker 拾色器，支持连续取色与多色彩空间
                ColorPicker(
                    color = selectedColor,
                    onColorChanged = { newColor ->
                        selectedColor = newColor
                        customHex = ""
                    },
                    colorSpace = colorSpaces[selectedColorSpaceIndex.coerceIn(0, colorSpaces.lastIndex)],
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 预设颜色网格。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 4,
            ) {
                presetColors.forEach { (color, name) ->
                    ColorPresetItem(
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

            // 自定义 HEX 输入。
            TextField(
                value = customHex,
                onValueChange = { hex ->
                    customHex = hex
                    val parsed = parseHexColor(hex)
                    if (parsed != null) {
                        selectedColor = Color(parsed)
                    }
                },
                label = strings.themeDialogCustomColorLabel,
                modifier = Modifier.fillMaxWidth(),
            )

            GlassDialogDualButtons(
                secondaryText = strings.cancel,
                onSecondaryClick = onDismiss,
                primaryText = strings.confirm,
                onPrimaryClick = {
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
            )
        }
    }
}

/**
 * 预设颜色项：色块 + 名称。
 */
@Composable
private fun ColorPresetItem(
    color: Int,
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(color))
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 2.dp,
                            color = MiuixTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp),
                        )
                    } else {
                        Modifier.border(
                            width = 1.dp,
                            color = MiuixTheme.colorScheme.outline,
                            shape = RoundedCornerShape(8.dp),
                        )
                    }
                ),
        )
        Text(
            text = name,
            style = MiuixTheme.textStyles.footnote2,
        )
    }
}

/**
 * 解析 HEX 颜色字符串，支持 #RRGGBB 与 RRGGBB 两种格式。
 *
 * @return 解析成功返回 ARGB Int；失败返回 null。
 */
internal fun parseHexColor(hex: String): Int? {
    val trimmed = hex.trim()
    if (trimmed.isBlank()) return null
    val withoutHash = if (trimmed.startsWith("#")) trimmed.substring(1) else trimmed
    if (withoutHash.length != 6) return null
    // toInt(16) 会接受前导 +/- 号，必须先逐字符校验，否则 "+12345" 会被当成合法色值。
    if (!withoutHash.all { it.isHexDigit() }) return null
    // 固定不透明（alpha = 0xFF），与 ColorPickPage 行为一致。
    return 0xFF000000.toInt() or withoutHash.toInt(16)
}

private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

/**
 * 默认种子色：对齐 Flutter 版默认蓝色。
 */
internal const val DEFAULT_SEED_COLOR = 0xFF2196F3.toInt()

