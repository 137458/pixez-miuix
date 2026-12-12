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
