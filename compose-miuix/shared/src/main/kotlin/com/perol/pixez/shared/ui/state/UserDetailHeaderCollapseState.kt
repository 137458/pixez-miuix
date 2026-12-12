package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.math.roundToInt

/**
 * 个人主页共享可折叠头部状态机（资料区收起/展开与吸顶边界管理）。
 *
 * 用于 MIUIX 与 COUI 双皮肤个人主页：在唯一一份个人资料区下方承载「作品 / 收藏」主 TabRow，
 * 上滑时优先收起资料区并让主 TabRow 吸顶，列表回顶后下拉先展开资料区再向外传递。
 */
@Stable
class UserDetailHeaderCollapseState(
    initialOffsetPx: Float = 0f,
) {
    private var hasMeasuredPositiveBounds = false

    /** 资料区允许折叠的最大像素高度（等于资料区测量高度，非负）。 */
    var maxCollapsePx by mutableIntStateOf(0)
        private set

    /** 当前头部垂直折叠偏移（像素），稳态位于 [-maxCollapsePx, 0f]。 */
    var offsetPx by mutableFloatStateOf(initialOffsetPx.coerceAtMost(0f))
        private set

    /** 资料区当前可见高度（像素），用于布局测量收缩占位。 */
    val visibleHeaderHeightPx: Int
        get() = if (maxCollapsePx <= 0) 0 else (maxCollapsePx + offsetPx).roundToInt().coerceIn(0, maxCollapsePx)

    /** 资料区是否处于完全展开状态。 */
    val isFullyExpanded: Boolean
        get() = offsetPx >= -0.5f

    /** 更新资料区测量高度并在测量就绪后钳制折叠偏移。 */
    fun updateMaxCollapsePx(heightPx: Int) {
        val clampedMax = heightPx.coerceAtLeast(0)
        if (clampedMax > 0) {
            hasMeasuredPositiveBounds = true
            if (maxCollapsePx != clampedMax) {
                maxCollapsePx = clampedMax
            }
            val clampedOffset = offsetPx.coerceIn(-clampedMax.toFloat(), 0f)
            if (offsetPx != clampedOffset) {
                offsetPx = clampedOffset
            }
        } else {
            if (maxCollapsePx != 0) {
                maxCollapsePx = 0
            }
            // 仅当曾测出过正高度而后降为 0 时归零；未测出高度前保留恢复快照里的负偏移。
            if (hasMeasuredPositiveBounds && offsetPx != 0f) {
                offsetPx = 0f
            }
        }
    }

    /** 上滑预滚动：仅当向上滑动（deltaY < 0）且可继续收起时消费偏移，返回实际消耗的 Y 像素。 */
    fun onPreScroll(deltaY: Float): Float {
        if (deltaY >= 0f || maxCollapsePx <= 0) return 0f
        val previous = offsetPx
        val next = (previous + deltaY).coerceIn(-maxCollapsePx.toFloat(), 0f)
        offsetPx = next
        return next - previous
    }

    /** 列表回顶后的下拉：仅当向下滑动（availableY > 0）且资料区未完全展开时消费偏移，返回实际消耗的 Y 像素。 */
    fun onPostScroll(availableY: Float): Float {
        if (availableY <= 0f || maxCollapsePx <= 0) return 0f
        val previous = offsetPx
        val next = (previous + availableY).coerceIn(-maxCollapsePx.toFloat(), 0f)
        offsetPx = next
        return next - previous
    }

    /** 转为供下方列表挂载的 [NestedScrollConnection]。 */
    fun asNestedScrollConnection(): NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            Offset(0f, onPreScroll(available.y))

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            Offset(0f, onPostScroll(available.y))
    }
}

/** 计算资料区在全屏层内的垂直放置位置（支持滑入顶栏模糊区并随吸顶后网格滚出）。 */
internal fun resolveCollapsedProfileHeaderTopPx(
    topPaddingPx: Int,
    offsetPx: Float,
    visibleHeaderHeightPx: Int,
    activeGridTopScrollPx: Int,
    headerHeightPx: Int,
    suppressCollapsedHeaderInTopBar: Boolean,
): Int {
    val safeHeaderHeight = headerHeightPx.coerceAtLeast(0)
    if (suppressCollapsedHeaderInTopBar && visibleHeaderHeightPx == 0) {
        return -safeHeaderHeight
    }
    val baseTop = topPaddingPx + offsetPx.roundToInt()
    if (visibleHeaderHeightPx > 0) return baseTop
    val clampedScroll = activeGridTopScrollPx.coerceAtLeast(0)
    // 使用 Long 判定避免 Int.MAX_VALUE 减法溢出
    if (clampedScroll.toLong() >= baseTop.toLong() + safeHeaderHeight.toLong()) {
        return -safeHeaderHeight
    }
    return baseTop - clampedScroll
}

/** 计算资料区顶部裁剪像素：跨 Tab 切回且吸顶后下拉展开时只从顶栏下沿展开，避免突入顶栏区。 */
internal fun resolveProfileHeaderVisibleClipTopPx(
    topPaddingPx: Int,
    headerTopPx: Int,
    suppressCollapsedHeaderInTopBar: Boolean,
): Int {
    if (!suppressCollapsedHeaderInTopBar) return 0
    return (topPaddingPx - headerTopPx).coerceAtLeast(0)
}

/** 计算网格内容层顶部裁剪像素：资料区未完全收起时裁在资料区下沿，收起后放开至 0 以穿过顶栏模糊区。 */
internal fun resolveContentClipTopPx(
    topPaddingPx: Int,
    visibleHeaderHeightPx: Int,
): Int = if (visibleHeaderHeightPx > 0) topPaddingPx.coerceAtLeast(0) + visibleHeaderHeightPx else 0

/** 计算顶部渐变模糊层高度：资料区收起过程中平滑过渡并延伸至吸顶主 Tab 栏下沿。 */
internal fun resolveBlurredBarHeightPx(
    topPaddingPx: Int,
    visibleHeaderHeightPx: Int,
    mainTabHeightPx: Int,
): Int {
    val safeTabHeight = mainTabHeightPx.coerceAtLeast(0)
    val tabExtension = (safeTabHeight - visibleHeaderHeightPx.coerceAtLeast(0)).coerceIn(0, safeTabHeight)
    return topPaddingPx.coerceAtLeast(0) + tabExtension
}

/** 从交错网格首项位置换算内容顶部滚出像素（用于同步移出已吸顶的资料区，避免整数溢出）。 */
internal fun resolveGridTopScrollPx(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    isVisibleItemsEmpty: Boolean,
    firstItemOffsetY: Int?,
): Int {
    if (isVisibleItemsEmpty) {
        return if (firstVisibleItemIndex > 0) Int.MAX_VALUE else firstVisibleItemScrollOffset.coerceAtLeast(0)
    }
    val offsetY = firstItemOffsetY ?: return Int.MAX_VALUE
    return (-offsetY).coerceAtLeast(0)
}

/** 在 Tab 切换或状态恢复时同步顶栏模糊用的 contentOffset。 */
internal fun resolveUserDetailContentOffset(
    currentContentOffset: Float,
    collapseOffsetPx: Float,
    visibleHeaderHeightPx: Int,
    isFullyExpanded: Boolean,
    isCurrentListAtTop: Boolean,
    suppressCollapsedHeaderInTopBar: Boolean,
    fadeThresholdPx: Float,
): Float {
    if (isCurrentListAtTop && isFullyExpanded) return 0f
    if (isCurrentListAtTop && visibleHeaderHeightPx == 0 && suppressCollapsedHeaderInTopBar) return 0f
    if (!isCurrentListAtTop) {
        return currentContentOffset.coerceAtMost(-fadeThresholdPx.coerceAtLeast(0f))
    }
    return currentContentOffset.coerceAtMost(collapseOffsetPx.coerceAtMost(0f))
}
