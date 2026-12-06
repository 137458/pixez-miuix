package com.perol.pixez.shared.data.settings

/**
 * 用户在设置中选择的系统级卡片转场协议偏好。
 *
 * 持久化值由 [storageValue] 决定；读取一律走 [fromStorageValue]，未知值与空值回落 [AUTO]。
 * 枚举落在 data 层，避免设置仓储反向依赖 ui 层的动画包。
 */
enum class SystemCardTransitionPreference(val storageValue: String) {
    AUTO("auto"),
    OFFICIAL("official"),
    OPLUS_LEGACY("oplus_legacy"),
    VIVO_ONESHOT("vivo_oneshot"),
    XIAOMI_ROUNDED("xiaomi_rounded"),
    OFF("off"),
    ;

    companion object {
        fun fromStorageValue(raw: String?): SystemCardTransitionPreference {
            val normalized = raw?.trim()?.lowercase() ?: return AUTO
            return entries.firstOrNull { it.storageValue == normalized } ?: AUTO
        }
    }
}
