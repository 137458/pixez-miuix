package com.perol.pixez.shared.ui.theme

import com.perol.pixez.shared.data.settings.ThemeColorSpecPreference
import com.perol.pixez.shared.data.settings.ThemePalettePreference
import com.perol.pixez.shared.ui.i18n.ZhCnStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemePaletteUiTest {

    @Test
    fun `palette and color spec display labels are non-blank and distinct`() {
        val paletteLabels = ThemePalettePreference.entries.map { it.label(ZhCnStrings) }
        assertTrue(paletteLabels.all { it.isNotBlank() })
        assertEquals(ThemePalettePreference.entries.size, paletteLabels.distinct().size)

        val specLabels = ThemeColorSpecPreference.entries.map { it.label(ZhCnStrings) }
        assertTrue(specLabels.all { it.isNotBlank() })
        assertEquals(ThemeColorSpecPreference.entries.size, specLabels.distinct().size)
    }

    @Test
    fun `resolveColorSpecUiState handles supported, fixed 2021, and CMF fixed 2026 styles`() {
        val tonal2025 = resolveColorSpecUiState(
            paletteStyle = ThemePalettePreference.TONAL_SPOT,
            colorSpec = ThemeColorSpecPreference.SPEC_2025,
            strings = ZhCnStrings,
        )
        assertTrue(tonal2025.selectable)
        assertTrue(tonal2025.showValue)
        assertEquals(1, tonal2025.selectedIndex)
        assertEquals(ZhCnStrings.themeColorSpecSummarySupported, tonal2025.summary)

        val fixed2021 = resolveColorSpecUiState(
            paletteStyle = ThemePalettePreference.MONOCHROME,
            colorSpec = ThemeColorSpecPreference.SPEC_2025,
            strings = ZhCnStrings,
        )
        assertFalse(fixed2021.selectable)
        assertTrue(fixed2021.showValue)
        assertEquals(0, fixed2021.selectedIndex)
        assertEquals(ZhCnStrings.themeColorSpecSummaryFixed2021, fixed2021.summary)

        val cmf = resolveColorSpecUiState(
            paletteStyle = ThemePalettePreference.CMF,
            colorSpec = ThemeColorSpecPreference.SPEC_2021,
            strings = ZhCnStrings,
        )
        assertFalse(cmf.selectable)
        assertFalse(cmf.showValue)
        assertEquals(ZhCnStrings.themeColorSpecSummaryFixed2026, cmf.summary)
    }
}
