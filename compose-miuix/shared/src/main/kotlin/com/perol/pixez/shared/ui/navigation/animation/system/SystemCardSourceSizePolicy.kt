package com.perol.pixez.shared.ui.navigation.animation.system

/**
 * 系统窗口卡片转场的来源位图尺寸上限。
 *
 * 超长卡片（例如单列布局下的极长条漫）会生成超过 GPU 纹理上限的离屏位图，
 * 系统协议无法可靠承载；此时应主动拒绝系统转场并回退应用内卡片动画，
 * 避免捕获失败或超大位图导致转场整体失效。
 */
internal fun isSystemCardSourceSizeSupported(width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0) return false
    // 单边超过 GPU 常用纹理上限（4096）或总像素超过 8M 时，离屏位图成本与失败风险都不可控。
    if (width > MAX_SYSTEM_CARD_SOURCE_EDGE || height > MAX_SYSTEM_CARD_SOURCE_EDGE) return false
    return width.toLong() * height.toLong() <= MAX_SYSTEM_CARD_SOURCE_PIXELS
}

private const val MAX_SYSTEM_CARD_SOURCE_EDGE = 4096
private const val MAX_SYSTEM_CARD_SOURCE_PIXELS = 8_000_000L
