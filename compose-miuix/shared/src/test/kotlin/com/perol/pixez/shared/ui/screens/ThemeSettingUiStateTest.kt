package com.perol.pixez.shared.ui.screens

import androidx.compose.ui.graphics.Color
import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.theme.AppThemeSettings
import com.perol.pixez.shared.ui.theme.resolveAppThemeSpec
import com.perol.pixez.shared.ui.theme.toThemeController
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 主题设置页交互状态、预览插画色板映射与 HEX 输入辅助函数测试。
 */
class ThemeSettingUiStateTest {

    @Test
    fun `resolveThemeModeSelection 解析跟随系统与实际明暗状态`() {
        val sysLight = resolveThemeModeSelection(themeMode = 0, systemInDarkTheme = false)
        assertTrue(sysLight.isSystem)
        assertFalse(sysLight.resolvedDark)

        val sysDark = resolveThemeModeSelection(themeMode = 0, systemInDarkTheme = true)
        assertTrue(sysDark.isSystem)
        assertTrue(sysDark.resolvedDark)

        val fixedLight = resolveThemeModeSelection(themeMode = 1, systemInDarkTheme = true)
        assertFalse(fixedLight.isSystem)
        assertFalse(fixedLight.resolvedDark)

        val fixedDark = resolveThemeModeSelection(themeMode = 2, systemInDarkTheme = false)
        assertFalse(fixedDark.isSystem)
        assertTrue(fixedDark.resolvedDark)

        val fallback = resolveThemeModeSelection(themeMode = 99, systemInDarkTheme = true)
        assertTrue(fallback.isSystem)
        assertTrue(fallback.resolvedDark)
    }

    @Test
    fun `点击预览卡片与切换跟随系统开关映射正确的 themeMode`() {
        assertEquals(1, themeModeAfterPreviewCardClick(dark = false))
        assertEquals(2, themeModeAfterPreviewCardClick(dark = true))

        assertEquals(0, themeModeAfterFollowSystemToggle(followSystem = true, currentResolvedDark = false))
        assertEquals(0, themeModeAfterFollowSystemToggle(followSystem = true, currentResolvedDark = true))
        assertEquals(1, themeModeAfterFollowSystemToggle(followSystem = false, currentResolvedDark = false))
        assertEquals(2, themeModeAfterFollowSystemToggle(followSystem = false, currentResolvedDark = true))
    }

    @Test
    fun `resolveThemeIllustrationPalette 在种子色与 AMOLED 纯黑下保持清晰对比度`() {
        val pinkSeed = 0xFFE91E63.toInt()
        val lightSpec = resolveAppThemeSpec(
            AppThemeSettings(
                themeMode = 1,
                isAmoled = false,
                useDynamicColor = false,
                seedColor = pinkSeed,
                paletteStyle = ThemePalettePreference.TONAL_SPOT,
                colorSpec = ThemeColorSpecPreference.SPEC_2021,
            ),
            systemInDarkTheme = false,
        )
        val lightColors = lightSpec.toThemeController().lightColors
        val lightPalette = resolveThemeIllustrationPalette(
            colors = lightColors,
            isMonetPalette = lightSpec.colorSchemeMode == ColorSchemeMode.MonetLight,
        )
        assertEquals(Color(0xFFF6F7F9), lightPalette.background)
        assertEquals(Color(pinkSeed), lightPalette.accentPanel)
        assertEquals(Color.White, lightPalette.secondaryPanel)

        val amoledSpec = resolveAppThemeSpec(
            AppThemeSettings(
                themeMode = 2,
                isAmoled = true,
                useDynamicColor = false,
                seedColor = pinkSeed,
                paletteStyle = ThemePalettePreference.TONAL_SPOT,
                colorSpec = ThemeColorSpecPreference.SPEC_2021,
            ),
            systemInDarkTheme = true,
        )
        val amoledColors = amoledSpec.toThemeController().darkColors
        val amoledPalette = resolveThemeIllustrationPalette(
            colors = amoledColors,
            isMonetPalette = amoledSpec.colorSchemeMode == ColorSchemeMode.MonetDark,
        )
        assertEquals(Color.Black, amoledPalette.background)
        assertNotEquals(
            amoledPalette.background,
            amoledPalette.secondaryPanel,
            "AMOLED 纯黑模式下普通面板必须回退至 surfaceContainerHigh 以保留边界轮廓",
        )
    }

    @Test
    fun `formatRgbHex6 与 normalizeHexInput 正确规范化六位十六进制输入`() {
        assertEquals("2196F3", formatRgbHex6(0xFF2196F3.toInt()))
        assertEquals("0A0B0C", formatRgbHex6(0x000A0B0C))

        assertEquals("2196F3", normalizeHexInput("#2196f3"))
        assertEquals("2196F3", normalizeHexInput("#FF2196f3"))
        assertEquals("123456", normalizeHexInput("12g3z456"))
        assertEquals("123456", normalizeHexInput("1234567"))
        assertEquals("ABC", normalizeHexInput("a#b c"))
    }
}
