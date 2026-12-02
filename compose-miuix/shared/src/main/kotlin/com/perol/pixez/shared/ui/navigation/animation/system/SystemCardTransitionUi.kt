package com.perol.pixez.shared.ui.navigation.animation.system

import com.perol.pixez.shared.ui.i18n.AppStrings

/** 供 MIUIX 与 COUI 设置页共用的系统级卡片转场选项顺序。 */
internal val SystemCardTransitionPreferenceOptions: List<SystemCardTransitionPreference> = listOf(
    SystemCardTransitionPreference.AUTO,
    SystemCardTransitionPreference.OFFICIAL,
    SystemCardTransitionPreference.OPLUS_LEGACY,
    SystemCardTransitionPreference.VIVO_ONESHOT,
    SystemCardTransitionPreference.XIAOMI_ROUNDED,
    SystemCardTransitionPreference.OFF,
)

internal fun SystemCardTransitionPreference.label(strings: AppStrings): String = when (this) {
    SystemCardTransitionPreference.AUTO -> strings.systemCardTransitionModeAuto
    SystemCardTransitionPreference.OFFICIAL -> strings.systemCardTransitionModeOfficial
    SystemCardTransitionPreference.OPLUS_LEGACY -> strings.systemCardTransitionModeOplus
    SystemCardTransitionPreference.VIVO_ONESHOT -> strings.systemCardTransitionModeVivo
    SystemCardTransitionPreference.XIAOMI_ROUNDED -> strings.systemCardTransitionModeXiaomi
    SystemCardTransitionPreference.OFF -> strings.systemCardTransitionModeOff
}

internal fun SystemCardTransitionMethod.label(strings: AppStrings): String? = when (this) {
    SystemCardTransitionMethod.OFFICIAL -> strings.systemCardTransitionModeOfficial
    SystemCardTransitionMethod.OPLUS_LEGACY -> strings.systemCardTransitionModeOplus
    SystemCardTransitionMethod.VIVO_ONESHOT -> strings.systemCardTransitionModeVivo
    SystemCardTransitionMethod.XIAOMI_ROUNDED -> strings.systemCardTransitionModeXiaomi
    SystemCardTransitionMethod.NONE -> null
}

/** 解析交互设置页中系统级卡片转场选项的副标题提示文案。 */
internal fun resolveSystemCardTransitionSummary(
    preference: SystemCardTransitionPreference,
    probedMethod: SystemCardTransitionMethod,
    lastOpenedMethod: SystemCardTransitionMethod?,
    strings: AppStrings,
): String {
    if (preference == SystemCardTransitionPreference.OFF) {
        return strings.systemCardTransitionSummary
    }
    val activeMethod = probedMethod.takeIf { it != SystemCardTransitionMethod.NONE }
        ?: lastOpenedMethod?.takeIf {
            it != SystemCardTransitionMethod.NONE &&
                (preference == SystemCardTransitionPreference.AUTO || it.matchesPreference(preference))
        }
    val label = activeMethod?.label(strings)
    return if (label != null) {
        strings.systemCardTransitionStatusActive.replace("%s", label)
    } else {
        strings.systemCardTransitionStatusFallback
    }
}

private fun SystemCardTransitionMethod.matchesPreference(
    preference: SystemCardTransitionPreference,
): Boolean = when (preference) {
    SystemCardTransitionPreference.OFFICIAL -> this == SystemCardTransitionMethod.OFFICIAL
    SystemCardTransitionPreference.OPLUS_LEGACY -> this == SystemCardTransitionMethod.OPLUS_LEGACY
    SystemCardTransitionPreference.VIVO_ONESHOT -> this == SystemCardTransitionMethod.VIVO_ONESHOT
    SystemCardTransitionPreference.XIAOMI_ROUNDED -> this == SystemCardTransitionMethod.XIAOMI_ROUNDED
    SystemCardTransitionPreference.AUTO -> this != SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.OFF -> false
}
