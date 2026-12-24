package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.components.LocalBackdrop

import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.mutableFloatStateOf
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.AppConstants
import kotlin.math.max
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.perol.pixez.shared.ui.navigation.MiuixBottomBarStyle
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.input.KeyboardType
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import com.perol.pixez.shared.data.settings.parseCrossAdapterWidthInput

/**
 * 布局设置页：管理悬浮底栏、屏幕刷新率、竖屏与横屏的自适应/固定列数。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun LayoutSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    // 页面状态：从 SettingsRepository 读取当前布局设置，用于驱动组件显示与回写。
    var crossCount by remember { mutableStateOf(settingsRepository.crossCount) }
    var hCrossCount by remember { mutableStateOf(settingsRepository.hCrossCount) }
    var crossAdapt by remember { mutableStateOf(settingsRepository.crossAdapt) }
    var crossAdapterWidth by remember { mutableStateOf(settingsRepository.crossAdapterWidth) }
    var hCrossAdapt by remember { mutableStateOf(settingsRepository.hCrossAdapt) }
    var hCrossAdapterWidth by remember { mutableStateOf(settingsRepository.hCrossAdapterWidth) }
    var useFloatingBottomBar by remember { mutableStateOf(settingsRepository.useFloatingBottomBar) }
    var miuixBottomBarStyle by remember {
        mutableStateOf(MiuixBottomBarStyle.fromStorageValue(settingsRepository.miuixBottomBarStyle))
    }
    var displayMode by remember { mutableIntStateOf(settingsRepository.displayMode) }

    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val bottomBarStyleLabels = remember(strings) {
        listOf(
            strings.floatingBottomBarStyleGlass,
            strings.floatingBottomBarStyleIos,
        )
    }
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    val crossCountOptions = SettingsRepository.CROSS_COUNT_OPTIONS

    // 显示模式下拉选项：索引与 displayMode 数值一一对应（0 跟随系统 / 1 60Hz / 2 高刷）。
    val displayModeLabels = remember(strings) {
        listOf(
            strings.platformDisplayModeFollowSystem,
            strings.refreshRate60Hz,
            strings.refreshRateHigh,
        )
    }

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingLayout,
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
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        // MIUIX 浮动底栏在 API 31-33 有 Blur 兜底，开关不置灰；COUI 侧才按 API 34 置灰。
                        SwitchPreference(
                            title = strings.floatingBottomBar,
                            summary = if (useFloatingBottomBar) {
                                strings.floatingBottomBarSummaryOn
                            } else {
                                strings.floatingBottomBarSummaryOff
                            },
                            checked = useFloatingBottomBar,
                            onCheckedChange = { checked ->
                                useFloatingBottomBar = checked
                                settingsRepository.useFloatingBottomBar = checked
                            },
                        )
                        if (useFloatingBottomBar) {
                            GlassDropdownPreference(
                                backdrop = LocalBackdrop.current,
                                title = strings.floatingBottomBarStyle,
                                items = bottomBarStyleLabels,
                                selectedIndex = miuixBottomBarStyle.storageValue.coerceIn(0, bottomBarStyleLabels.lastIndex),
                                onSelectedIndexChange = { index ->
                                    val next = MiuixBottomBarStyle.fromStorageValue(index)
                                    miuixBottomBarStyle = next
                                    settingsRepository.miuixBottomBarStyle = next.storageValue
                                },
                            )
                        }
                    }
                }

                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        GlassDropdownPreference(
                            backdrop = LocalBackdrop.current,
                            title = strings.dialogDisplayMode,
                            items = displayModeLabels,
                            selectedIndex = displayMode.coerceIn(0, displayModeLabels.lastIndex),
                            onSelectedIndexChange = { index ->
                                displayMode = index
                                settingsRepository.displayMode = index
                            },
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.couiLayoutPortraitSection)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        SwitchPreference(
                            title = strings.crossAdaptAuto,
                            summary = if (crossAdapt) strings.crossAdaptAutoSummaryOn else strings.crossAdaptAutoSummaryOff,
                            checked = crossAdapt,
                            onCheckedChange = { checked ->
                                crossAdapt = checked
                                settingsRepository.crossAdapt = checked
                            },
                        )
                        if (crossAdapt) {
                            AdapterWidthSlider(
                                width = crossAdapterWidth,
                                onWidthChangeFinished = { newWidth ->
                                    crossAdapterWidth = newWidth
                                    settingsRepository.crossAdapterWidth = newWidth
                                },
                            )
                        } else {
                            GlassDropdownPreference(
                                backdrop = LocalBackdrop.current,
                                title = strings.crossCountPortrait,
                                items = crossCountOptions,
                                selectedIndex = (crossCount - 2).coerceIn(0, crossCountOptions.lastIndex),
                                onSelectedIndexChange = { index ->
                                    val count = index + 2
                                    crossCount = count
                                    settingsRepository.crossCount = count
                                },
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = strings.couiLayoutLandscapeSection)
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        SwitchPreference(
                            title = strings.crossAdaptAuto,
                            summary = if (hCrossAdapt) strings.crossAdaptAutoSummaryOn else strings.crossAdaptAutoSummaryOff,
                            checked = hCrossAdapt,
                            onCheckedChange = { checked ->
                                hCrossAdapt = checked
                                settingsRepository.hCrossAdapt = checked
                            },
                        )
                        if (hCrossAdapt) {
                            AdapterWidthSlider(
                                width = hCrossAdapterWidth,
                                onWidthChangeFinished = { newWidth ->
                                    hCrossAdapterWidth = newWidth
                                    settingsRepository.hCrossAdapterWidth = newWidth
                                },
                            )
                        } else {
                            GlassDropdownPreference(
                                backdrop = LocalBackdrop.current,
                                title = strings.crossCountLandscape,
                                items = crossCountOptions,
                                selectedIndex = (hCrossCount - 2).coerceIn(0, crossCountOptions.lastIndex),
                                onSelectedIndexChange = { index ->
                                    val count = index + 2
                                    hCrossCount = count
                                    settingsRepository.hCrossCount = count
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
 * 宽度阈值滑块与实时预览。
 *
 * 滑块右侧数值可直接点击切换为行内输入框：输入框跟随页面滚动，天然避让输入法；
 * 滑块拖动保留连续调节。
 */
@Composable
private fun AdapterWidthSlider(
    width: Int,
    onWidthChangeFinished: (Int) -> Unit,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val bottomBarStyleLabels = remember(strings) {
        listOf(
            strings.floatingBottomBarStyleGlass,
            strings.floatingBottomBarStyleIos,
        )
    }
    var sliderValue by remember(width) { mutableFloatStateOf(width.toFloat()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val widthInputState = rememberTextFieldState()
    val inputText = widthInputState.text.toString()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(editing) {
        if (editing) focusRequester.requestFocus()
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
    ) {
        val containerWidth = maxWidth.value
        val columnCount = max((containerWidth / sliderValue).toInt(), 1)

        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            SliderPreference(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                title = strings.crossAdapterThreshold.format(sliderValue.toInt(), columnCount),
                valueText = null,
                endActions = {
                    if (!editing) {
                        // 数值即入口：点击切换为行内输入，避免小屏长距离拖动才能命中目标阈值。
                        Text(
                            text = strings.unitDp.format(sliderValue.toInt()),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    widthInputState.setTextAndPlaceCursorAtEnd(sliderValue.toInt().toString())
                                    editing = true
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                },
                valueRange = SettingsRepository.CROSS_ADAPTER_WIDTH_MIN.toFloat()..SettingsRepository.CROSS_ADAPTER_WIDTH_MAX.toFloat(),
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                onValueChangeFinished = {
                    onWidthChangeFinished(sliderValue.toInt())
                },
            )

            if (editing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextField(
                        state = widthInputState,
                        inputTransformation = AdapterWidthInputTransformation,
                        label = strings.crossAdapterWidthInputHint,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    )
                    TextButton(
                        text = strings.cancel,
                        onClick = {
                            editing = false
                            focusManager.clearFocus()
                        },
                    )
                    TextButton(
                        text = strings.confirm,
                        enabled = parseCrossAdapterWidthInput(inputText) != null,
                        onClick = {
                            val parsed = parseCrossAdapterWidthInput(inputText)
                            if (parsed != null) {
                                sliderValue = parsed.toFloat()
                                onWidthChangeFinished(parsed)
                            }
                            editing = false
                            focusManager.clearFocus()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            Text(
                text = strings.crossAdapterPreview,
                style = MiuixTheme.textStyles.subtitle,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            Box(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            ) {
                PreviewGrid(
                    columnCount = columnCount,
                    itemCount = AppConstants.CrossAdapter.PREVIEW_ITEM_COUNT,
                )
            }
        }
    }
}

private val AdapterWidthInputTransformation = InputTransformation {
    val current = asCharSequence().toString()
    val normalized = normalizeAdapterWidthInput(current)
    if (current != normalized) replace(0, length, normalized)
}

internal fun normalizeAdapterWidthInput(raw: String): String =
    raw.filter { it in '0'..'9' }.take(4)

/**
 * 简易网格预览：使用纯色方块展示当前阈值下的列数效果。
 */
@Composable
private fun PreviewGrid(
    columnCount: Int,
    itemCount: Int,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.5f),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false,
    ) {
        items(itemCount) { index ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MiuixTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}
