package com.perol.pixez.shared.ui.theme

import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.i18n.AppStrings

/** 色彩规范行在设置页中的展示与交互状态。 */
internal data class ColorSpecSelectionUiState(
    val selectable: Boolean,
    val selectedIndex: Int,
    val showValue: Boolean,
    val summary: String,
)

/** 返回调色板风格的本地化展示标题。 */
internal fun ThemePalettePreference.label(strings: AppStrings): String = when (this) {
    ThemePalettePreference.TONAL_SPOT -> strings.themePaletteTonalSpot
    ThemePalettePreference.NEUTRAL -> strings.themePaletteNeutral
    ThemePalettePreference.VIBRANT -> strings.themePaletteVibrant
    ThemePalettePreference.EXPRESSIVE -> strings.themePaletteExpressive
    ThemePalettePreference.RAINBOW -> strings.themePaletteRainbow
    ThemePalettePreference.FRUIT_SALAD -> strings.themePaletteFruitSalad
    ThemePalettePreference.MONOCHROME -> strings.themePaletteMonochrome
    ThemePalettePreference.FIDELITY -> strings.themePaletteFidelity
    ThemePalettePreference.CONTENT -> strings.themePaletteContent
    ThemePalettePreference.CMF -> strings.themePaletteCmf
}

/** 返回色彩规范版本的本地化展示标题。 */
internal fun ThemeColorSpecPreference.label(strings: AppStrings): String = when (this) {
    ThemeColorSpecPreference.SPEC_2021 -> strings.themeColorSpec2021
    ThemeColorSpecPreference.SPEC_2025 -> strings.themeColorSpec2025
}

/** 根据所选调色板风格解析色彩规范选择器的可用性、展示索引与说明文案。 */
internal fun resolveColorSpecUiState(
    paletteStyle: ThemePalettePreference,
    colorSpec: ThemeColorSpecPreference,
    strings: AppStrings,
): ColorSpecSelectionUiState = when {
    paletteStyle.usesFixedSpec2026 -> ColorSpecSelectionUiState(
        selectable = false,
        selectedIndex = 1,
        showValue = false,
        summary = strings.themeColorSpecSummaryFixed2026,
    )
    paletteStyle.supportsSpec2025 -> ColorSpecSelectionUiState(
        selectable = true,
        selectedIndex = ThemeColorSpecPreference.entries.indexOf(colorSpec).coerceAtLeast(0),
        showValue = true,
        summary = strings.themeColorSpecSummarySupported,
    )
    else -> ColorSpecSelectionUiState(
        selectable = false,
        selectedIndex = 0,
        showValue = true,
        summary = strings.themeColorSpecSummaryFixed2021,
    )
}
