package com.perol.pixez.shared.ui.navigation.animation.system

import com.itgsa.animation.sharedview.ViewAnimationType

enum class SystemCardTransitionMethod {
    OFFICIAL,
    OPLUS_LEGACY,
    VIVO_ONESHOT,
    XIAOMI_ROUNDED,
    NONE,
}

/**
 * 偏好枚举本体位于 data 层（[com.perol.pixez.shared.data.settings.SystemCardTransitionPreference]），
 * 此处仅为动画包内保持原有简单名引用，避免设置仓储反向依赖 ui 层。
 */
typealias SystemCardTransitionPreference = com.perol.pixez.shared.data.settings.SystemCardTransitionPreference

/** 系统窗口级卡片转场的生命周期阶段。 */
enum class SystemWindowMotionPhase(val returning: Boolean) {
    OPENING(false),
    OPENED(false),
    OPEN_CANCELLED(false),
    RETURNING(true),
    RETURNED(true),
    RETURN_CANCELLED(true),
}

/** 系统窗口转场阶段防乱序/防重入状态机。 */
internal class SystemWindowMotionPhaseTracker {
    var currentPhase: SystemWindowMotionPhase? = null
        private set
    var returnMotionEnabled: Boolean = false

    fun accept(phase: SystemWindowMotionPhase): Boolean {
        if (phase.returning && !returnMotionEnabled) return false
        if (currentPhase == phase || currentPhase == SystemWindowMotionPhase.RETURNED) return false
        if (currentPhase?.returning == true && !phase.returning) return false
        if (currentPhase == SystemWindowMotionPhase.RETURN_CANCELLED &&
            phase == SystemWindowMotionPhase.RETURNED
        ) {
            return false
        }
        currentPhase = phase
        return true
    }
}

internal data class SystemCardCapability(
    val method: SystemCardTransitionMethod = SystemCardTransitionMethod.NONE,
    val configurableBlur: Boolean = false,
    /** EXTRA_BACK_ANIM_TYPE 原始声明；null = 设备未声明，按协议不假定类型可写。 */
    val backAnimMetadata: String? = null,
    /** 标准 SDK 与原生无缝门面并存，使用该门面的返回更新契约。 */
    val oplusSdkWindow: Boolean = false,
    val systemConditionSummary: String? = null,
    val officialSupport: Int? = null,
    val canConfigureBackgroundScale: Boolean = false,
    val canConfigureColor: Boolean = false,
    val canRefreshBitmap: Boolean = false,
    val officialBoundsWindowCoordinates: Boolean = false,
) {
    val available: Boolean get() = method != SystemCardTransitionMethod.NONE
}

internal data class SystemCardWindowGeometry(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val displayId: Int,
    val rotation: Int,
    val densityDpi: Int,
)

internal data class OfficialCardReturnPlan(
    val backAnimType: Int?,
    val useSourceBounds: Boolean,
    val updateRadius: Boolean,
    val updateEffects: Boolean,
)

/** 第二段机器可读声明优先；旧描述未声明坐标系时按协议使用屏幕坐标。 */
internal fun officialBoundsUseWindowCoordinates(metadata: String?): Boolean {
    val token = metadata?.split('|')?.getOrNull(1)?.trim()
    if (token.equals("WINDOW", ignoreCase = true)) return true
    if (token.equals("SCREEN", ignoreCase = true)) return false
    return metadata?.contains("WINDOW", ignoreCase = true) == true
}

/** 只使用设备声明可写的参数；旧版 int 声明允许公开合法值。 */
internal fun supportsOfficialBackType(metadata: String?, type: String): Boolean {
    if (metadata == null) return false
    val names = metadata.split('|').getOrNull(1)?.split(',')?.map(String::trim).orEmpty()
    val declared = names.filter { it.startsWith("VIEW_ANIM_") }
    return declared.isEmpty() || type in declared
}

/** 来源失效后只选择不依赖卡片落点的退场；未声明可用类型时保留设备策略。 */
internal fun resolveOfficialReturnAnimType(
    metadata: String?,
    motionEnabled: Boolean,
    sourceAvailable: Boolean,
): Int? {
    val preferredTypes = when {
        !motionEnabled -> listOf("VIEW_ANIM_NONE", "VIEW_ANIM_FOLLOW_SYSTEM")
        !sourceAvailable -> listOf(
            "VIEW_ANIM_FOLLOW_SYSTEM",
            "VIEW_ANIM_FADE_OUT",
            "VIEW_ANIM_EXPLODE_OUT",
            "VIEW_ANIM_NONE",
        )
        else -> listOf("VIEW_ANIM_DEFAULT")
    }
    return when (preferredTypes.firstOrNull { supportsOfficialBackType(metadata, it) }) {
        "VIEW_ANIM_NONE" -> ViewAnimationType.VIEW_ANIM_NONE
        "VIEW_ANIM_FOLLOW_SYSTEM" -> ViewAnimationType.VIEW_ANIM_FOLLOW_SYSTEM
        "VIEW_ANIM_FADE_OUT" -> ViewAnimationType.VIEW_ANIM_FADE_OUT
        "VIEW_ANIM_EXPLODE_OUT" -> ViewAnimationType.VIEW_ANIM_EXPLODE_OUT
        "VIEW_ANIM_DEFAULT" -> ViewAnimationType.VIEW_ANIM_DEFAULT
        else -> null
    }
}

/** 此门面的默认类型不清除跳过标记；只在关闭前提交返回控制，且不更新仅支持打开的字段。 */
internal fun resolveOfficialCardReturnPlan(
    metadata: String?,
    oplusSdkWindow: Boolean,
    preparingToFinish: Boolean,
    motionEnabled: Boolean,
    sourceAvailable: Boolean,
): OfficialCardReturnPlan? {
    if (!preparingToFinish) return null
    val useSourceBounds = motionEnabled && sourceAvailable
    return OfficialCardReturnPlan(
        backAnimType = resolveOfficialReturnAnimType(metadata, motionEnabled, sourceAvailable),
        useSourceBounds = useSourceBounds,
        updateRadius = useSourceBounds && !oplusSdkWindow,
        updateEffects = !oplusSdkWindow,
    )
}

/** 分屏/小窗、缺少来源锚点或设备协议不可用时回退应用内 CardExpandLayer。 */
internal fun shouldAttemptSystemCardTransition(
    isMultiWindowOrFloating: Boolean,
    hasSourceAnchor: Boolean,
    capabilityAvailable: Boolean,
): Boolean = !isMultiWindowOrFloating && hasSourceAnchor && capabilityAvailable

/** 仅同窗、未切图且来源几何仍与打开时一致时才回飞原卡片。 */
internal fun shouldUseSourceReturnLanding(
    originIllustId: Long,
    displayedIllustId: Long,
    sameWindow: Boolean,
    anchorMatchesGeometry: Boolean,
): Boolean = originIllustId == displayedIllustId && sameWindow && anchorMatchesGeometry

/** 返回落点与打开时卡片纵横比允许的最大相对漂移倍率（对齐 BiliPai 1.35x 阈值）。 */
private const val MAX_RETURN_ASPECT_DRIFT_RATIO = 1.35f

/** 按用户协议偏好与设备探测结果解析最终应启用的系统转场协议。 */
internal fun resolvePreferredSystemMethod(
    preference: SystemCardTransitionPreference,
    officialAvailable: Boolean,
    oplusAvailable: Boolean,
    vivoAvailable: Boolean,
    xiaomiAvailable: Boolean,
    oplusBlocked: Boolean = false,
): SystemCardTransitionMethod = when (preference) {
    SystemCardTransitionPreference.OFF -> SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.OFFICIAL ->
        if (!oplusBlocked && officialAvailable) SystemCardTransitionMethod.OFFICIAL else SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.OPLUS_LEGACY ->
        if (!oplusBlocked && oplusAvailable) SystemCardTransitionMethod.OPLUS_LEGACY else SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.VIVO_ONESHOT ->
        if (vivoAvailable) SystemCardTransitionMethod.VIVO_ONESHOT else SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.XIAOMI_ROUNDED ->
        if (xiaomiAvailable) SystemCardTransitionMethod.XIAOMI_ROUNDED else SystemCardTransitionMethod.NONE
    SystemCardTransitionPreference.AUTO -> when {
        !oplusBlocked && officialAvailable -> SystemCardTransitionMethod.OFFICIAL
        !oplusBlocked && oplusAvailable -> SystemCardTransitionMethod.OPLUS_LEGACY
        vivoAvailable -> SystemCardTransitionMethod.VIVO_ONESHOT
        xiaomiAvailable -> SystemCardTransitionMethod.XIAOMI_ROUNDED
        else -> SystemCardTransitionMethod.NONE
    }
}

/** 窗口旋转、折叠开合或列数重排导致卡片纵横比剧变时（超过 1.35x），拒绝按错位比例回卡。 */
internal fun isReturnBoundsCompatibleWithOpeningGeometry(
    openingWidth: Int,
    openingHeight: Int,
    currentWidth: Int,
    currentHeight: Int,
): Boolean {
    if (openingWidth <= 1 || openingHeight <= 1 || currentWidth <= 1 || currentHeight <= 1) {
        return false
    }
    val openingAspect = openingWidth.toFloat() / openingHeight.toFloat()
    val currentAspect = currentWidth.toFloat() / currentHeight.toFloat()
    val ratio = if (currentAspect >= openingAspect) {
        currentAspect / openingAspect
    } else {
        openingAspect / currentAspect
    }
    return ratio.isFinite() && ratio <= MAX_RETURN_ASPECT_DRIFT_RATIO
}

/**
 * 判定系统级卡片转场来源矩形在窗口内是否可用。
 *
 * 必须至少与窗口根节点存在有效可见交集（排除 HorizontalPager 离屏缓存页），
 * 且在不支持离屏图层捕获（`allowPartial = false`，需 PixelCopy）时要求完整未被裁切。
 */
internal fun isSystemCardBoundsEligible(
    fullLeft: Float,
    fullTop: Float,
    fullRight: Float,
    fullBottom: Float,
    visibleLeft: Float,
    visibleTop: Float,
    visibleRight: Float,
    visibleBottom: Float,
    rootWidth: Float,
    rootHeight: Float,
    allowPartial: Boolean,
): Boolean {
    val visibleWidth = visibleRight - visibleLeft
    val visibleHeight = visibleBottom - visibleTop
    val overlapsRoot = visibleRight > 1f &&
        visibleBottom > 1f &&
        visibleLeft < rootWidth - 1f &&
        visibleTop < rootHeight - 1f
    if (!overlapsRoot || visibleWidth <= 1f || visibleHeight <= 1f) return false
    if (allowPartial) return true
    return kotlin.math.abs(fullLeft - visibleLeft) <= 1f &&
        kotlin.math.abs(fullTop - visibleTop) <= 1f &&
        kotlin.math.abs(fullRight - visibleRight) <= 1f &&
        kotlin.math.abs(fullBottom - visibleBottom) <= 1f
}
