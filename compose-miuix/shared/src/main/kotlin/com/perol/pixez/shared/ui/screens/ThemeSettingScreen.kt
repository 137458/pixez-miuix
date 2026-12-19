@file:OptIn(ExperimentalScrollBarApi::class, ExperimentalLayoutApi::class)

package com.perol.pixez.shared.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.MiuixGlassTabRow
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.skin.UiSkin
import com.perol.pixez.shared.ui.theme.AppThemeSettings
import com.perol.pixez.shared.ui.theme.label
import com.perol.pixez.shared.ui.theme.resolveColorSpecUiState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.ColorSpace
import top.yukonga.miuix.kmp.basic.HsvHueSlider
import top.yukonga.miuix.kmp.basic.HsvSaturationSlider
import top.yukonga.miuix.kmp.basic.HsvValueSlider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.OkHsvHueSlider
import top.yukonga.miuix.kmp.basic.OkHsvSaturationSlider
import top.yukonga.miuix.kmp.basic.OkHsvValueSlider
import top.yukonga.miuix.kmp.basic.OkLabAChannelSlider
import top.yukonga.miuix.kmp.basic.OkLabBChannelSlider
import top.yukonga.miuix.kmp.basic.OkLabLightnessSlider
import top.yukonga.miuix.kmp.basic.OkLchChromaSlider
import top.yukonga.miuix.kmp.basic.OkLchHueSlider
import top.yukonga.miuix.kmp.basic.OkLchLightnessSlider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.color.api.toHsv
import top.yukonga.miuix.kmp.color.api.toOkLab
import top.yukonga.miuix.kmp.color.api.toOkLch
import top.yukonga.miuix.kmp.color.core.Transforms
import top.yukonga.miuix.kmp.color.space.Hsv
import top.yukonga.miuix.kmp.color.space.OkHsv
import top.yukonga.miuix.kmp.color.space.OkLab
import top.yukonga.miuix.kmp.color.space.OkLch
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 主题设置页：采用 MIUIX 官方可视化明暗预览双卡、跟随系统开关、界面皮肤与调色板/种子色配置。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun ThemeSettingScreen(
    onBack: () -> Unit,
) {
    val settingsRepository = LocalSettingsRepository.current
    var themeMode by remember { mutableStateOf(settingsRepository.themeMode) }
    var isAmoled by remember { mutableStateOf(settingsRepository.isAmoled) }
    var useDynamicColor by remember { mutableStateOf(settingsRepository.useDynamicColor) }
    var seedColor by remember { mutableStateOf(settingsRepository.seedColor ?: DEFAULT_SEED_COLOR) }
    var paletteStyle by remember { mutableStateOf(settingsRepository.themePalettePreference) }
    var colorSpec by remember { mutableStateOf(settingsRepository.themeColorSpecPreference) }
    var uiSkinIndex by remember { mutableStateOf(settingsRepository.uiSkinIndex) }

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

    val strings = LocalStrings.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme
    val modeSelection = resolveThemeModeSelection(
        themeMode = themeMode,
        systemInDarkTheme = isSystemInDarkTheme(),
    )
    val currentSettings = AppThemeSettings(
        themeMode = themeMode,
        isAmoled = isAmoled,
        useDynamicColor = useDynamicColor,
        seedColor = seedColor,
        paletteStyle = paletteStyle,
        colorSpec = colorSpec,
    )

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingTheme,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) { paddingValues ->
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= AppConstants.Layout.WIDE_SCREEN_MIN_WIDTH_DP.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.surface)
                    .blurBackdropSource(backdrop),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = paddingValues,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                        .fillMaxWidth()
                        .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                ) {
                    item(key = "theme_mode_preview") {
                        ThemeModePreviewRow(
                            settings = currentSettings,
                            resolvedDark = modeSelection.resolvedDark,
                            isWideScreen = isWideScreen,
                            lightLabel = strings.themeModeLight,
                            darkLabel = strings.themeModeDark,
                            onSelectDarkMode = { dark ->
                                setThemeMode(themeModeAfterPreviewCardClick(dark))
                            },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }

                    item(key = "theme_follow_system") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            SwitchPreference(
                                title = strings.themeModeSystem,
                                checked = modeSelection.isSystem,
                                onCheckedChange = { followSystem ->
                                    setThemeMode(
                                        themeModeAfterFollowSystemToggle(
                                            followSystem = followSystem,
                                            currentResolvedDark = modeSelection.resolvedDark,
                                        ),
                                    )
                                },
                            )
                        }
                    }

                    item(key = "theme_skin") {
                        SmallTitle(text = strings.settingUiSkin)
                        Card(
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
                        Text(
                            text = strings.settingUiSkinSummary,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp),
                        )
                    }

                    item(key = "theme_color_options") {
                        SmallTitle(text = strings.themeSectionColorOptions)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            SwitchPreference(
                                title = strings.themeAmoled,
                                summary = strings.themeAmoledSummary,
                                checked = isAmoled,
                                onCheckedChange = ::setIsAmoled,
                            )
                            SwitchPreference(
                                title = strings.themeDynamicColor,
                                summary = if (useDynamicColor) {
                                    strings.themeDynamicColorSummaryOn
                                } else {
                                    strings.themeDynamicColorSummaryOff
                                },
                                checked = useDynamicColor,
                                onCheckedChange = ::setUseDynamicColor,
                            )
                            // MIUIX 动态取色启用时由系统壁纸直接提供调色板，隐藏仅对种子色生效的自定义参数避免误导。
                            AnimatedVisibility(visible = !useDynamicColor) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        title = strings.dialogPickSeedColor,
                                        summary = strings.dialogPickSeedColorSummary,
                                        holdDownState = showColorPicker,
                                        onClick = { showColorPicker = true },
                                        endActions = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = "#${formatRgbHex6(seedColor)}",
                                                    style = MiuixTheme.textStyles.body2,
                                                    color = colorScheme.onSurfaceVariantActions,
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .squircleClip(7.dp)
                                                        .background(Color(seedColor))
                                                        .squircleBorder(
                                                            width = 1.dp,
                                                            color = colorScheme.outline,
                                                            cornerRadius = 7.dp,
                                                        ),
                                                )
                                            }
                                        },
                                    )
                                    val paletteLabels = remember(strings) {
                                        ThemePalettePreference.entries.map { it.label(strings) }
                                    }
                                    GlassDropdownPreference(
                                        backdrop = backdrop,
                                        title = strings.themePaletteStyle,
                                        summary = strings.themePaletteStyleSummary,
                                        items = paletteLabels,
                                        selectedIndex = ThemePalettePreference.entries.indexOf(paletteStyle)
                                            .coerceAtLeast(0),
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
                        }
                    }

                    item(key = "theme_bottom_spacer") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
            VerticalScrollBar(
                adapter = rememberScrollBarAdapter(listState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(),
                trackPadding = paddingValues,
                topAppBarScrollBehavior = scrollBehavior,
            )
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
 * 颜色选择对话框：基于 MIUIX 官方通道滑块、ColorPalette 调色盘、预设色块与双向同步 GlassTextField。
 */
@Composable
private fun ColorPickerDialog(
    show: Boolean,
    currentColor: Int,
    onDismiss: () -> Unit,
    onColorSelected: (Int) -> Unit,
) {
    val strings = LocalStrings.current
    val toastSink = LocalToastSink.current
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    val presetColors = remember(strings) {
        listOf(
            0xFF00BCD4.toInt() to strings.themePresetCyan,
            0xFFE91E63.toInt() to strings.themePresetPink,
            0xFF4CAF50.toInt() to strings.themePresetGreen,
            0xFF795548.toInt() to strings.themePresetBrown,
            0xFF9C27B0.toInt() to strings.themePresetPurple,
            0xFF2196F3.toInt() to strings.themePresetBlue,
            0xFFFB7299.toInt() to strings.themePresetBilibiliPink,
        )
    }

    var selectedColor by remember(show, currentColor) {
        mutableStateOf(Color(0xFF000000.toInt() or (currentColor and 0x00FFFFFF)))
    }
    var usePaletteMode by rememberSaveable(show) { mutableStateOf(false) }
    var selectedColorSpaceIndex by rememberSaveable(show) { mutableStateOf(0) }
    var hexError by remember(show) { mutableStateOf(false) }
    val colorSpaces = remember {
        listOf(ColorSpace.HSV, ColorSpace.OKHSV, ColorSpace.OKLCH, ColorSpace.OKLAB)
    }
    val colorSpaceLabels = remember { listOf("HSV", "OKHSV", "OKLCH", "OKLAB") }

    val expectedHex = formatRgbHex6(selectedColor.toArgb())
    val currentExpectedHex by rememberUpdatedState(expectedHex)
    val hexState = rememberTextFieldState(initialText = expectedHex)

    LaunchedEffect(show, expectedHex) {
        if (show && hexState.text.toString() != expectedHex) {
            hexState.setTextAndPlaceCursorAtEnd(expectedHex)
            hexError = false
        }
    }

    LaunchedEffect(hexState) {
        snapshotFlow { hexState.text.toString() }.collect { currentHex ->
            if (currentHex.length == 6) {
                hexError = false
                if (currentHex != currentExpectedHex) {
                    parseHexColor(currentHex)?.let { parsed ->
                        selectedColor = Color(parsed)
                    }
                }
            }
        }
    }

    fun submitSelection() {
        val rawHex = hexState.text.toString()
        val parsed = parseHexColor(rawHex)
        if (parsed != null) {
            onColorSelected(parsed)
        } else {
            hexError = true
            toastSink(ToastData(strings.themeColorFormatError, ToastType.Error))
        }
    }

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
            val previewTextColor = if (selectedColor.luminance() > 0.5f) Color.Black else Color.White
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(selectedColor)
                    .border(
                        width = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = 0.35f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "#$expectedHex",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = previewTextColor,
                )
            }

            // GlassDialog 本身已提供玻璃底层，弹窗内标签行传 backdrop = null 走轮廓样式避免二次采样。
            MiuixGlassTabRow(
                tabs = listOf(strings.themeColorPickerModeSliders, strings.themeColorPickerModePalette),
                selectedTabIndex = if (usePaletteMode) 1 else 0,
                onTabSelected = { usePaletteMode = it == 1 },
                backdrop = null,
            )

            if (usePaletteMode) {
                ColorPalette(
                    color = selectedColor,
                    onColorChanged = { newColor ->
                        selectedColor = newColor.copy(alpha = 1f)
                    },
                    showPreview = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.themeColorSpace,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    MiuixGlassTabRow(
                        tabs = colorSpaceLabels,
                        selectedTabIndex = selectedColorSpaceIndex.coerceIn(0, colorSpaces.lastIndex),
                        onTabSelected = { selectedColorSpaceIndex = it },
                        backdrop = null,
                    )
                }

                OpaqueColorSliders(
                    color = selectedColor,
                    colorSpace = colorSpaces[selectedColorSpaceIndex.coerceIn(0, colorSpaces.lastIndex)],
                    onColorChanged = { newColor ->
                        selectedColor = newColor
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 4,
            ) {
                val activeArgb = selectedColor.copy(alpha = 1f).toArgb()
                presetColors.forEach { (color, name) ->
                    ColorPresetItem(
                        color = color,
                        name = name,
                        selected = color == activeArgb,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            selectedColor = Color(color)
                        },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassTextField(
                    state = hexState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = HexRgbInputTransformation,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { submitSelection() },
                    colors = if (hexError) {
                        GlassTextFieldDefaults.textFieldColors(
                            labelColor = colorScheme.error,
                            borderColor = colorScheme.error,
                        )
                    } else {
                        GlassTextFieldDefaults.textFieldColors()
                    },
                    label = "RRGGBB",
                    useLabelAsPlaceholder = true,
                    leadingIcon = {
                        Text(
                            text = "HEX: #",
                            textAlign = TextAlign.Center,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hexError) {
                    Text(
                        text = strings.themeColorFormatError,
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            GlassDialogDualButtons(
                secondaryText = strings.cancel,
                onSecondaryClick = onDismiss,
                primaryText = strings.confirm,
                onPrimaryClick = ::submitSelection,
            )
        }
    }
}

private data class ColorTriplet(val c0: Float, val c1: Float, val c2: Float)

private interface OpaqueColorSpaceCodec {
    fun encode(color: Color): ColorTriplet
    fun decode(triplet: ColorTriplet): Color
}

private object HsvCodec : OpaqueColorSpaceCodec {
    override fun encode(color: Color): ColorTriplet {
        val hsv = color.toHsv()
        return ColorTriplet(hsv.h, hsv.s / 100f, hsv.v / 100f)
    }

    override fun decode(triplet: ColorTriplet): Color =
        Hsv(triplet.c0, triplet.c1 * 100f, triplet.c2 * 100f).toColor(1f)
}

private object OkHsvCodec : OpaqueColorSpaceCodec {
    override fun encode(color: Color): ColorTriplet {
        val okhsv = Transforms.colorToOkhsv(color)
        return ColorTriplet(okhsv[0], okhsv[1], okhsv[2])
    }

    override fun decode(triplet: ColorTriplet): Color =
        OkHsv(triplet.c0, triplet.c1, triplet.c2).toColor(1f)
}

private object OkLchCodec : OpaqueColorSpaceCodec {
    override fun encode(color: Color): ColorTriplet {
        val oklch = color.toOkLch()
        return ColorTriplet(oklch.l / 100f, oklch.c / 100f, oklch.h / 360f)
    }

    override fun decode(triplet: ColorTriplet): Color =
        OkLch(triplet.c0 * 100f, triplet.c1 * 100f, triplet.c2 * 360f).toColor(1f)
}

private object OkLabCodec : OpaqueColorSpaceCodec {
    override fun encode(color: Color): ColorTriplet {
        val ok = color.toOkLab()
        return ColorTriplet(ok.l / 100f, (ok.a / 100f) * 0.4f, (ok.b / 100f) * 0.4f)
    }

    override fun decode(triplet: ColorTriplet): Color =
        OkLab(triplet.c0 * 100f, (triplet.c1 / 0.4f) * 100f, (triplet.c2 / 0.4f) * 100f).toColor(1f)
}

/**
 * 基于 MIUIX 官方独立通道滑块的不透明多色域拾色器：去除无意义 Alpha 滑块，保留灰阶色相记忆。
 */
@Composable
private fun OpaqueColorSliders(
    color: Color,
    colorSpace: ColorSpace,
    onColorChanged: (Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    val codec = remember(colorSpace) {
        when (colorSpace) {
            ColorSpace.OKHSV -> OkHsvCodec
            ColorSpace.OKLCH -> OkLchCodec
            ColorSpace.OKLAB -> OkLabCodec
            ColorSpace.HSV -> HsvCodec
        }
    }
    androidx.compose.runtime.key(colorSpace) {
        val currentOnColorChanged by rememberUpdatedState(onColorChanged)
        val currentExternalColor by rememberUpdatedState(color)
        var triplet by remember { mutableStateOf(codec.encode(color)) }
        var lastAppliedExternalArgb by remember { mutableStateOf(color.toArgb()) }
        val selectedColorState = remember { derivedStateOf { codec.decode(triplet) } }

        SideEffect {
            val externalArgb = color.toArgb()
            val internalArgb = selectedColorState.value.toArgb()
            if (externalArgb != lastAppliedExternalArgb && externalArgb != internalArgb) {
                lastAppliedExternalArgb = externalArgb
                triplet = codec.encode(color)
            }
        }

        fun updateTriplet(next: ColorTriplet) {
            triplet = next
            val newColor = selectedColorState.value
            if (newColor.toArgb() != currentExternalColor.toArgb()) {
                currentOnColorChanged(newColor)
            }
        }

        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (colorSpace) {
                ColorSpace.HSV -> {
                    HsvHueSlider(
                        currentHue = triplet.c0,
                        onHueChanged = { updateTriplet(triplet.copy(c0 = it * 360f)) },
                    )
                    HsvSaturationSlider(
                        currentHue = triplet.c0,
                        currentSaturation = triplet.c1,
                        onSaturationChanged = { updateTriplet(triplet.copy(c1 = it)) },
                    )
                    HsvValueSlider(
                        currentHue = triplet.c0,
                        currentSaturation = triplet.c1,
                        currentValue = triplet.c2,
                        onValueChanged = { updateTriplet(triplet.copy(c2 = it)) },
                    )
                }

                ColorSpace.OKHSV -> {
                    OkHsvHueSlider(
                        currentH = triplet.c0,
                        onHueChanged = { updateTriplet(triplet.copy(c0 = it)) },
                    )
                    OkHsvSaturationSlider(
                        currentH = triplet.c0,
                        currentS = triplet.c1,
                        onSaturationChanged = { updateTriplet(triplet.copy(c1 = it)) },
                    )
                    OkHsvValueSlider(
                        currentH = triplet.c0,
                        currentS = triplet.c1,
                        currentV = triplet.c2,
                        onValueChanged = { updateTriplet(triplet.copy(c2 = it)) },
                    )
                }

                ColorSpace.OKLCH -> {
                    OkLchHueSlider(
                        currentL = triplet.c0,
                        currentC = triplet.c1,
                        currentH = triplet.c2,
                        onHueChanged = { updateTriplet(triplet.copy(c2 = it)) },
                    )
                    OkLchLightnessSlider(
                        currentL = triplet.c0,
                        currentC = triplet.c1,
                        currentH = triplet.c2,
                        onLightnessChanged = { updateTriplet(triplet.copy(c0 = it)) },
                    )
                    OkLchChromaSlider(
                        currentL = triplet.c0,
                        currentC = triplet.c1,
                        currentH = triplet.c2,
                        onChromaChanged = { updateTriplet(triplet.copy(c1 = it)) },
                    )
                }

                ColorSpace.OKLAB -> {
                    OkLabLightnessSlider(
                        currentL = triplet.c0,
                        currentA = triplet.c1,
                        currentB = triplet.c2,
                        onLightnessChanged = { updateTriplet(triplet.copy(c0 = it)) },
                    )
                    OkLabAChannelSlider(
                        currentL = triplet.c0,
                        currentA = triplet.c1,
                        currentB = triplet.c2,
                        onAChanged = { updateTriplet(triplet.copy(c1 = it)) },
                    )
                    OkLabBChannelSlider(
                        currentL = triplet.c0,
                        currentA = triplet.c1,
                        currentB = triplet.c2,
                        onBChanged = { updateTriplet(triplet.copy(c2 = it)) },
                    )
                }
            }
        }
    }
}

/**
 * 预设颜色项：超椭圆色块 + 名称，提供单选语义。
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
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
            }
            .squircleClip(10.dp)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .squircleClip(10.dp)
                .background(Color(color))
                .squircleBorder(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline,
                    cornerRadius = 10.dp,
                ),
        )
        Text(
            text = name,
            style = MiuixTheme.textStyles.footnote2,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
        )
    }
}

private val HexRgbInputTransformation = InputTransformation {
    val normalized = normalizeHexInput(asCharSequence().toString())
    if (asCharSequence().toString() != normalized) {
        replace(0, length, normalized)
    }
}

/** 将 ARGB 整数格式化为 6 位大写 RGB HEX（不含 `#`）。 */
internal fun formatRgbHex6(argb: Int): String {
    val rgb = argb and 0x00FFFFFF
    return rgb.toString(16).uppercase().padStart(6, '0')
}

/** 规范化用户输入的 HEX 文本：过滤非十六进制字符并转为大写，支持粘贴 8 位 ARGB 时剥离 Alpha，上限 6 位。 */
internal fun normalizeHexInput(raw: String): String {
    val filtered = raw.filter { it.isHexDigit() }.uppercase()
    return when {
        filtered.length == 8 -> filtered.takeLast(6)
        filtered.length > 6 -> filtered.take(6)
        else -> filtered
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
