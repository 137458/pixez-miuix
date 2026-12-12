package com.perol.pixez.shared.ui.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 个人主页共享可折叠头部状态机的单元测试。
 *
 * 覆盖上滑收起、下拉回顶后展开、高度变化重钳制与从保留快照延迟恢复的边界行为。
 */
class UserDetailHeaderCollapseStateTest {

    @Test
    fun `上滑仅在可折叠区间内消费偏移并让可见高度逐步收缩至零`() {
        val state = UserDetailHeaderCollapseState()
        state.updateMaxCollapsePx(200)

        assertEquals(200, state.visibleHeaderHeightPx)
        assertTrue(state.isFullyExpanded)

        // 首次上滑 80px：全部用于收起资料区
        val consumed1 = state.onPreScroll(-80f)
        assertEquals(-80f, consumed1, 0.001f)
        assertEquals(-80f, state.offsetPx, 0.001f)
        assertEquals(120, state.visibleHeaderHeightPx)
        assertFalse(state.isFullyExpanded)

        // 再次上滑 160px：只剩 120px 可收起，超出部分留给列表滚动
        val consumed2 = state.onPreScroll(-160f)
        assertEquals(-120f, consumed2, 0.001f)
        assertEquals(-200f, state.offsetPx, 0.001f)
        assertEquals(0, state.visibleHeaderHeightPx)

        // 完全吸顶后继续上滑不再消费
        assertEquals(0f, state.onPreScroll(-50f), 0.001f)
    }

    @Test
    fun `onPreScroll 不拦截向下滑动，列表回顶后由 onPostScroll 展开`() {
        val state = UserDetailHeaderCollapseState()
        state.updateMaxCollapsePx(150)
        state.onPreScroll(-150f)

        // 向下滑动时 onPreScroll 必须放行，让列表先滚回顶部
        assertEquals(0f, state.onPreScroll(60f), 0.001f)
        assertEquals(-150f, state.offsetPx, 0.001f)

        // 列表回顶后剩余下拉进入 onPostScroll 展开资料区
        val expanded1 = state.onPostScroll(90f)
        assertEquals(90f, expanded1, 0.001f)
        assertEquals(-60f, state.offsetPx, 0.001f)
        assertEquals(90, state.visibleHeaderHeightPx)

        // 超出展开所需距离时仅消费剩余 60px，余量继续向外层（大标题/下拉刷新）传递
        val expanded2 = state.onPostScroll(100f)
        assertEquals(60f, expanded2, 0.001f)
        assertEquals(0f, state.offsetPx, 0.001f)
        assertEquals(150, state.visibleHeaderHeightPx)
        assertTrue(state.isFullyExpanded)
    }

    @Test
    fun `首帧恢复负偏移在测量高度就绪前保持有效，测量后按实际高度钳制`() {
        val restored = UserDetailHeaderCollapseState(initialOffsetPx = -180f)
        assertEquals(-180f, restored.offsetPx, 0.001f)
        assertEquals(0, restored.visibleHeaderHeightPx)

        // 测量到更大高度 240px：保留恢复的 -180f 偏移
        restored.updateMaxCollapsePx(240)
        assertEquals(-180f, restored.offsetPx, 0.001f)
        assertEquals(60, restored.visibleHeaderHeightPx)

        // 若资料折叠导致高度缩小到 120px：偏移钳制到 -120f
        restored.updateMaxCollapsePx(120)
        assertEquals(-120f, restored.offsetPx, 0.001f)
        assertEquals(0, restored.visibleHeaderHeightPx)

        // 已测量过正高度后高度降为 0：归零，不滞留负偏移
        restored.updateMaxCollapsePx(0)
        assertEquals(0f, restored.offsetPx, 0.001f)
    }
}
