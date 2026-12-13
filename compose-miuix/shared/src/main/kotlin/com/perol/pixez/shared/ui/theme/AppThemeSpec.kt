package com.perol.pixez.shared.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.screens.DEFAULT_SEED_COLOR
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 主题设置快照：调用方（RootContent）从 SettingsRepository 读出的全部主题相关取值。
 *
 * 快照是纯数据，不持有仓储引用，因此「设置 -> 主题参数」的映射可在无组合环境中断言（nav10）。
 *
 * @param themeMode 0 跟随系统，1 浅色，2 深色。
 * @param isAmoled 是否开启 AMOLED 纯黑深色模式。
 * @param useDynamicColor 是否使用 Monet 动态颜色。
 * @param seedColor 非动态色模式下的种子色（ARGB）。
 * @param paletteStyle 调色板风格偏好。
 * @param colorSpec 色彩规范偏好。
 */
internal data class AppThemeSettings(
    val themeMode: Int,
    val isAmoled: Boolean,
    val useDynamicColor: Boolean,
    val seedColor: Int,
    val paletteStyle: ThemePalettePreference = ThemePalettePreference.TONAL_SPOT,
    val colorSpec: ThemeColorSpecPreference = ThemeColorSpecPreference.SPEC_2021,
) {
    companion object {
        /** 从 [SettingsRepository] 构造完整主题设置快照（含向后兼容默认值）。 */
        fun from(
            settingsRepository: SettingsRepository,
            defaultSeedColor: Int = DEFAULT_SEED_COLOR,
        ): AppThemeSettings = AppThemeSettings(
            themeMode = settingsRepository.themeMode,
            isAmoled = settingsRepository.isAmoled,
            useDynamicColor = settingsRepository.useDynamicColor,
            seedColor = settingsRepository.seedColor ?: defaultSeedColor,
            paletteStyle = settingsRepository.themePalettePreference,
            colorSpec = settingsRepository.themeColorSpecPreference,
        )
    }
}

/** 将数据层调色板偏好映射至 MIUIX [ThemePaletteStyle]。 */
internal fun ThemePalettePreference.toMiuixPaletteStyle(): ThemePaletteStyle = when (this) {
    ThemePalettePreference.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    ThemePalettePreference.NEUTRAL -> ThemePaletteStyle.Neutral
    ThemePalettePreference.VIBRANT -> ThemePaletteStyle.Vibrant
    ThemePalettePreference.EXPRESSIVE -> ThemePaletteStyle.Expressive
    ThemePalettePreference.RAINBOW -> ThemePaletteStyle.Rainbow
    ThemePalettePreference.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    ThemePalettePreference.MONOCHROME -> ThemePaletteStyle.Monochrome
    ThemePalettePreference.FIDELITY -> ThemePaletteStyle.Fidelity
    ThemePalettePreference.CONTENT -> ThemePaletteStyle.Content
    ThemePalettePreference.CMF -> ThemePaletteStyle.Cmf
}

/** 将数据层色彩规范偏好映射至 MIUIX [ThemeColorSpec]。 */
internal fun ThemeColorSpecPreference.toMiuixColorSpec(): ThemeColorSpec = when (this) {
    ThemeColorSpecPreference.SPEC_2021 -> ThemeColorSpec.Spec2021
    ThemeColorSpecPreference.SPEC_2025 -> ThemeColorSpec.Spec2025
}

/**
 * 主题策略解析结果（值类型）：[ThemeController] 装配所需的全部主题参数与明暗判定。
 *
 * @param colorSchemeMode 明暗/动态色策略，直接交给 MIUIX 主题控制器。
 * @param keyColor 非动态色模式下的种子色；动态色模式下为 null（由系统取色）。
 * @param lightColors 固定浅色色板。
 * @param darkColors AMOLED 深色色板；未开启 AMOLED 时为 null，沿用 MIUIX 默认深色。
 * @param resolvedDark 当前实际明暗（AMOLED 与动态色均不影响明暗判定，与 colorSchemeMode 同源）。
 * @param paletteStyle 调色板风格，交给 MIUIX 主题控制器与种子色派生流程。
 * @param colorSpec 色彩规范版本，交给 MIUIX 主题控制器与种子色派生流程。
 */
internal data class AppThemeSpec(
    val colorSchemeMode: ColorSchemeMode,
    val keyColor: Color?,
    val lightColors: Colors,
    val darkColors: Colors?,
    val resolvedDark: Boolean,
    val paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    val colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
)

/**
 * 把设置快照解析为主题策略的纯函数（nav10）。
 *
 * 逐条映射规则：
 * - 动态取色开启时进入 Monet 族且 `keyColor = null`（由系统动态取色）；
 * - 非动态色下若选择了非默认调色板风格或 Spec2025，且非「AMOLED + 当前深色」，则进入 Monet 族并保留 `keyColor`
 *   以触发 MIUIX `ThemeController` 的 `colorsFromSeed`；
 * - 默认 `TonalSpot + Spec2021` 或「AMOLED + 当前深色」走 `System/Light/Dark` 保持默认浅灰白卡与纯黑 AMOLED 表面。
 *
 * @param systemInDarkTheme 系统明暗（themeMode = 0 时采用）；组合层由 isSystemInDarkTheme() 提供。
 */
internal fun resolveAppThemeSpec(
    settings: AppThemeSettings,
    systemInDarkTheme: Boolean,
): AppThemeSpec {
    val paletteStyle = settings.paletteStyle.toMiuixPaletteStyle()
    val colorSpec = settings.colorSpec.toMiuixColorSpec()
    val resolvedDark = when (settings.themeMode) {
        1 -> false
        2 -> true
        else -> systemInDarkTheme
    }
    val useMonetSeedPalette = !settings.useDynamicColor &&
        (paletteStyle != ThemePaletteStyle.TonalSpot || colorSpec != ThemeColorSpec.Spec2021) &&
        !(settings.isAmoled && resolvedDark)
    val colorSchemeMode = if (settings.useDynamicColor || useMonetSeedPalette) {
        when (settings.themeMode) {
            1 -> ColorSchemeMode.MonetLight
            2 -> ColorSchemeMode.MonetDark
            else -> ColorSchemeMode.MonetSystem
        }
    } else {
        when (settings.themeMode) {
            1 -> ColorSchemeMode.Light
            2 -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.System
        }
    }
    return AppThemeSpec(
        colorSchemeMode = colorSchemeMode,
        keyColor = if (settings.useDynamicColor) null else Color(settings.seedColor),
        lightColors = AppLightColors,
        darkColors = if (settings.isAmoled) AppAmoledDarkColors else null,
        resolvedDark = resolvedDark,
        paletteStyle = paletteStyle,
        colorSpec = colorSpec,
    )
}

/** 按本策略装配 MIUIX 主题控制器；非动态取色模式下同步把种子色注入浅色/深色主强调槽位，并透传调色板风格与色彩规范。 */
internal fun AppThemeSpec.toThemeController(): ThemeController {
    val effectiveLightColors = keyColor?.let { seed -> lightColors.withSeedAccent(seed, isDark = false) }
        ?: lightColors
    val effectiveDarkColors = if (keyColor != null) {
        (darkColors ?: darkColorScheme()).withSeedAccent(keyColor, isDark = true)
    } else {
        darkColors
    }
    return if (effectiveDarkColors != null) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            lightColors = effectiveLightColors,
            darkColors = effectiveDarkColors,
            colorSpec = colorSpec,
            paletteStyle = paletteStyle,
        )
    } else {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            lightColors = effectiveLightColors,
            colorSpec = colorSpec,
            paletteStyle = paletteStyle,
        )
    }
}

private fun Colors.withSeedAccent(seed: Color, isDark: Boolean): Colors {
    val onAccent = if (seed.luminance() > 0.5f) Color.Black else Color.White
    val accentVariant = if (isDark) lerp(seed, Color.White, 0.22f) else seed
    return copy(
        primary = seed,
        onPrimary = onAccent,
        primaryVariant = accentVariant,
        onPrimaryVariant = accentVariant,
        primaryContainer = seed,
        onPrimaryContainer = onAccent,
    )
}

/** 自定义浅色色板：背景为浅灰色（#F6F7F9），卡片/容器为纯白，显式指定高对比度深色文本前景色。 */
private val AppLightColors: Colors = lightColorScheme(
    background = Color(0xFFF6F7F9),
    surface = Color(0xFFF6F7F9),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F1F4),
    surfaceContainerHighest = Color(0xFFE5E7EB),
    onBackground = Color(0xFF191919),
    onSurface = Color(0xFF191919),
    onSurfaceContainer = Color(0xFF191919),
    onSurfaceVariantSummary = Color(0xFF666666),
    onSurfaceSecondary = Color(0xFF888888),
)

/** AMOLED 深色色板：背景与表面设为纯黑，前景为高对比浅色。 */
private val AppAmoledDarkColors: Colors = darkColorScheme(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF121212),
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color(0xFF1E1E1E),
    surfaceContainerHighest = Color(0xFF2C2C2C),
    onBackground = Color(0xFFF3F4F6),
    onSurface = Color(0xFFF3F4F6),
    onSurfaceContainer = Color(0xFFF3F4F6),
    onSurfaceVariantSummary = Color(0xFF9CA3AF),
    onSurfaceSecondary = Color(0xFF9CA3AF),
)
