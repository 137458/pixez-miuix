package com.perol.pixez.shared.ui.theme

import androidx.compose.ui.graphics.Color
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.testutil.InMemorySettings
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 主题策略纯函数（nav10）回归：设置快照 -> 主题参数的映射与渲染结果逐字段等价。
 *
 * 断言的是从 RootContent 原样搬迁过来的映射规则，覆盖明暗三态、AMOLED 与动态色开关；
 * 这些组合正是主题设置页会写出的取值。
 */
class AppThemeSpecTest {

    private fun settings(
        themeMode: Int = 0,
        isAmoled: Boolean = false,
        useDynamicColor: Boolean = false,
        seedColor: Int = 0xFF3482FF.toInt(),
        paletteStyle: ThemePalettePreference = ThemePalettePreference.TONAL_SPOT,
        colorSpec: ThemeColorSpecPreference = ThemeColorSpecPreference.SPEC_2021,
    ) = AppThemeSettings(
        themeMode = themeMode,
        isAmoled = isAmoled,
        useDynamicColor = useDynamicColor,
        seedColor = seedColor,
        paletteStyle = paletteStyle,
        colorSpec = colorSpec,
    )

    @Test
    fun `themeMode 三态解析明暗与 ColorSchemeMode`() {
        val followSystemLight = resolveAppThemeSpec(settings(themeMode = 0), systemInDarkTheme = false)
        assertEquals(ColorSchemeMode.System, followSystemLight.colorSchemeMode)
        assertEquals(false, followSystemLight.resolvedDark, "跟随系统 + 系统浅色应解析为浅色")

        val followSystemDark = resolveAppThemeSpec(settings(themeMode = 0), systemInDarkTheme = true)
        assertEquals(ColorSchemeMode.System, followSystemDark.colorSchemeMode)
        assertEquals(true, followSystemDark.resolvedDark, "跟随系统 + 系统深色应解析为深色")

        val light = resolveAppThemeSpec(settings(themeMode = 1), systemInDarkTheme = true)
        assertEquals(ColorSchemeMode.Light, light.colorSchemeMode)
        assertEquals(false, light.resolvedDark, "强制浅色不受系统深色影响")

        val dark = resolveAppThemeSpec(settings(themeMode = 2), systemInDarkTheme = false)
        assertEquals(ColorSchemeMode.Dark, dark.colorSchemeMode)
        assertEquals(true, dark.resolvedDark, "强制深色不受系统浅色影响")
    }

    @Test
    fun `动态色开关切换 Monet 模式并清空种子色`() {
        assertEquals(
            ColorSchemeMode.MonetSystem,
            resolveAppThemeSpec(settings(themeMode = 0, useDynamicColor = true), systemInDarkTheme = false).colorSchemeMode,
        )
        assertEquals(
            ColorSchemeMode.MonetLight,
            resolveAppThemeSpec(settings(themeMode = 1, useDynamicColor = true), systemInDarkTheme = false).colorSchemeMode,
        )
        assertEquals(
            ColorSchemeMode.MonetDark,
            resolveAppThemeSpec(settings(themeMode = 2, useDynamicColor = true), systemInDarkTheme = false).colorSchemeMode,
        )

        val dynamic = resolveAppThemeSpec(settings(useDynamicColor = true), systemInDarkTheme = false)
        assertNull(dynamic.keyColor, "动态色模式下不注入种子色")

        val seeded = resolveAppThemeSpec(
            settings(useDynamicColor = false, seedColor = 0xFF123456.toInt()),
            systemInDarkTheme = false,
        )
        assertEquals(Color(0xFF123456), seeded.keyColor, "非动态色模式使用设置中的种子色")
    }

    @Test
    fun `AMOLED 开关决定深色色板是否被覆盖`() {
        val normal = resolveAppThemeSpec(settings(isAmoled = false), systemInDarkTheme = false)
        assertNull(normal.darkColors, "未开启 AMOLED 时不覆盖深色色板（沿用 Miuix 默认）")

        val amoled = resolveAppThemeSpec(settings(isAmoled = true), systemInDarkTheme = false)
        val darkColors = assertNotNull(amoled.darkColors, "开启 AMOLED 时必须提供纯黑深色色板")
        assertEquals(Color.Black, darkColors.background, "AMOLED 背景为纯黑")
        assertEquals(Color.Black, darkColors.surface, "AMOLED 表面为纯黑")
        assertEquals(Color(0xFF121212), darkColors.surfaceVariant, "AMOLED 次级表面保留 #121212")
        assertEquals(Color(0xFFF3F4F6), darkColors.onBackground, "AMOLED 前景为高对比浅色")
    }

    @Test
    fun `浅色色板固定为浅灰背景与纯白容器`() {
        val spec = resolveAppThemeSpec(settings(), systemInDarkTheme = true)
        assertEquals(Color(0xFFF6F7F9), spec.lightColors.background, "浅色背景为 #F6F7F9")
        assertEquals(Color(0xFFF6F7F9), spec.lightColors.surface, "浅色表面为 #F6F7F9")
        assertEquals(Color.White, spec.lightColors.surfaceContainer, "浅色容器为纯白")
        assertEquals(Color(0xFF191919), spec.lightColors.onBackground, "浅色前景为 #191919")
        // 深色系统主题不改变浅色色板：两套色板分别供明暗两态使用。
        assertEquals(
            resolveAppThemeSpec(settings(), systemInDarkTheme = false).lightColors.background,
            spec.lightColors.background,
        )
    }

    @Test
    fun `主题参数整体对同一快照稳定`() {
        val snapshot = settings(themeMode = 2, isAmoled = true)
        val first = resolveAppThemeSpec(snapshot, systemInDarkTheme = false)
        val second = resolveAppThemeSpec(snapshot, systemInDarkTheme = false)
        assertTrue(first == second, "同一设置快照必须解析出相等结果（remember 键稳定）")
    }

    @Test
    fun `AppThemeSettings from 读取仓储全部主题配置且保留默认兜底`() {
        val repo = SettingsRepository(InMemorySettings())
        val defaults = AppThemeSettings.from(repo)
        assertEquals(0, defaults.themeMode)
        assertFalse(defaults.isAmoled)
        assertFalse(defaults.useDynamicColor)
        assertEquals(0xFF2196F3.toInt(), defaults.seedColor)
        assertEquals(ThemePalettePreference.TONAL_SPOT, defaults.paletteStyle)
        assertEquals(ThemeColorSpecPreference.SPEC_2021, defaults.colorSpec)

        repo.themeMode = 2
        repo.isAmoled = true
        repo.useDynamicColor = true
        repo.seedColor = 0xFFE91E63.toInt()
        repo.themePalettePreference = ThemePalettePreference.EXPRESSIVE
        repo.themeColorSpecPreference = ThemeColorSpecPreference.SPEC_2025

        val customized = AppThemeSettings.from(repo)
        assertEquals(2, customized.themeMode)
        assertTrue(customized.isAmoled)
        assertTrue(customized.useDynamicColor)
        assertEquals(0xFFE91E63.toInt(), customized.seedColor)
        assertEquals(ThemePalettePreference.EXPRESSIVE, customized.paletteStyle)
        assertEquals(ThemeColorSpecPreference.SPEC_2025, customized.colorSpec)
    }

    @Test
    fun `paletteStyle 与 colorSpec 完整映射至 ThemeController 且非默认风格启用 Monet 种子模式`() {
        val expectedStyles = listOf(
            ThemePalettePreference.TONAL_SPOT to ThemePaletteStyle.TonalSpot,
            ThemePalettePreference.NEUTRAL to ThemePaletteStyle.Neutral,
            ThemePalettePreference.VIBRANT to ThemePaletteStyle.Vibrant,
            ThemePalettePreference.EXPRESSIVE to ThemePaletteStyle.Expressive,
            ThemePalettePreference.RAINBOW to ThemePaletteStyle.Rainbow,
            ThemePalettePreference.FRUIT_SALAD to ThemePaletteStyle.FruitSalad,
            ThemePalettePreference.MONOCHROME to ThemePaletteStyle.Monochrome,
            ThemePalettePreference.FIDELITY to ThemePaletteStyle.Fidelity,
            ThemePalettePreference.CONTENT to ThemePaletteStyle.Content,
            ThemePalettePreference.CMF to ThemePaletteStyle.Cmf,
        )
        expectedStyles.forEach { (pref, expectedStyle) ->
            val spec = resolveAppThemeSpec(settings(paletteStyle = pref), systemInDarkTheme = false)
            assertEquals(expectedStyle, spec.paletteStyle)
            val controller = spec.toThemeController()
            assertEquals(expectedStyle, controller.paletteStyle)
            val expectedMode = if (pref == ThemePalettePreference.TONAL_SPOT) {
                ColorSchemeMode.System
            } else {
                ColorSchemeMode.MonetSystem
            }
            assertEquals(
                expectedMode,
                controller.colorSchemeMode,
                "风格 $pref 应解析为 $expectedMode 以触发 ThemeController.colorsFromSeed",
            )
            assertEquals(Color(0xFF3482FF), controller.keyColor)
        }
    }

    @Test
    fun `Spec2025 启用 Monet 种子模式并透传至 ThemeController，动态色模式下保持 keyColor 为空`() {
        val spec2025Controller = resolveAppThemeSpec(
            settings(
                themeMode = 1,
                paletteStyle = ThemePalettePreference.TONAL_SPOT,
                colorSpec = ThemeColorSpecPreference.SPEC_2025,
            ),
            systemInDarkTheme = false,
        ).toThemeController()

        assertEquals(ColorSchemeMode.MonetLight, spec2025Controller.colorSchemeMode)
        assertEquals(Color(0xFF3482FF), spec2025Controller.keyColor)
        assertEquals(ThemeColorSpec.Spec2025, spec2025Controller.colorSpec)
        assertEquals(ThemePaletteStyle.TonalSpot, spec2025Controller.paletteStyle)

        val dynamicController = resolveAppThemeSpec(
            settings(
                themeMode = 2,
                useDynamicColor = true,
                paletteStyle = ThemePalettePreference.VIBRANT,
                colorSpec = ThemeColorSpecPreference.SPEC_2025,
            ),
            systemInDarkTheme = false,
        ).toThemeController()
        assertEquals(ColorSchemeMode.MonetDark, dynamicController.colorSchemeMode)
        assertNull(dynamicController.keyColor)
        assertEquals(ThemePaletteStyle.Vibrant, dynamicController.paletteStyle)
        assertEquals(ThemeColorSpec.Spec2025, dynamicController.colorSpec)
    }

    @Test
    fun `AMOLED 深色态优先保留纯黑表面而浅色态仍支持 Monet 调色板派生`() {
        val amoledDarkSpec = resolveAppThemeSpec(
            settings(
                themeMode = 2,
                isAmoled = true,
                useDynamicColor = false,
                seedColor = 0xFF2196F3.toInt(),
                paletteStyle = ThemePalettePreference.MONOCHROME,
            ),
            systemInDarkTheme = true,
        )
        assertEquals(ColorSchemeMode.Dark, amoledDarkSpec.colorSchemeMode)
        assertEquals(Color.Black, amoledDarkSpec.toThemeController().darkColors.background)
        assertEquals(ThemePaletteStyle.Monochrome, amoledDarkSpec.toThemeController().paletteStyle)

        val amoledSystemLightSpec = resolveAppThemeSpec(
            settings(
                themeMode = 0,
                isAmoled = true,
                useDynamicColor = false,
                seedColor = 0xFF2196F3.toInt(),
                paletteStyle = ThemePalettePreference.VIBRANT,
            ),
            systemInDarkTheme = false,
        )
        assertEquals(ColorSchemeMode.MonetSystem, amoledSystemLightSpec.colorSchemeMode)
        assertEquals(Color(0xFF2196F3), amoledSystemLightSpec.keyColor)
        assertEquals(ThemePaletteStyle.Vibrant, amoledSystemLightSpec.paletteStyle)
    }
}
