package com.perol.pixez.shared.data.settings

/**
 * 主题调色板生成风格偏好（映射至 UI 层的 MIUIX `ThemePaletteStyle`）。
 *
 * 持久化值由 [storageValue] 决定；读取一律走 [fromStorageValue]，未知值与空值回落 [TONAL_SPOT]。
 * 枚举落在 data 层，避免设置仓储反向依赖 ui 层。
 */
enum class ThemePalettePreference(
    val storageValue: String,
    val supportsSpec2025: Boolean = false,
) {
    TONAL_SPOT("tonal_spot", supportsSpec2025 = true),
    NEUTRAL("neutral", supportsSpec2025 = true),
    VIBRANT("vibrant", supportsSpec2025 = true),
    EXPRESSIVE("expressive", supportsSpec2025 = true),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    CMF("cmf"),
    ;

    val usesFixedSpec2026: Boolean
        get() = this == CMF

    companion object {
        fun fromStorageValue(raw: String?): ThemePalettePreference {
            val normalized = raw?.trim()?.lowercase()?.replace('-', '_') ?: return TONAL_SPOT
            return entries.firstOrNull { it.storageValue == normalized } ?: TONAL_SPOT
        }
    }
}

/**
 * 主题色彩规范版本偏好（映射至 UI 层的 MIUIX `ThemeColorSpec`）。
 *
 * 持久化值由 [storageValue] 决定；读取一律走 [fromStorageValue]，未知值与空值回落 [SPEC_2021]。
 */
enum class ThemeColorSpecPreference(val storageValue: String) {
    SPEC_2021("spec_2021"),
    SPEC_2025("spec_2025"),
    ;

    companion object {
        fun fromStorageValue(raw: String?): ThemeColorSpecPreference {
            val normalized = raw?.trim()?.lowercase()?.replace('-', '_') ?: return SPEC_2021
            return entries.firstOrNull { it.storageValue == normalized } ?: SPEC_2021
        }
    }
}
