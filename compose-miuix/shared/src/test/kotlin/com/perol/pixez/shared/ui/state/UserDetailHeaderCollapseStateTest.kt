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

    @Test
    fun `资料区折叠时可滑入顶栏后方，吸顶后随列表滚出且不溢出`() {
        // 展开态停在顶栏下沿
        assertEquals(
            180,
            resolveCollapsedProfileHeaderTopPx(
                topPaddingPx = 180,
                offsetPx = 0f,
                visibleHeaderHeightPx = 300,
                activeGridTopScrollPx = 0,
                headerHeightPx = 300,
                suppressCollapsedHeaderInTopBar = false,
            ),
        )

        // 折叠中滑入 [0, topPaddingPx] 接受顶栏渐变模糊
        assertEquals(
            60,
            resolveCollapsedProfileHeaderTopPx(
                topPaddingPx = 180,
                offsetPx = -120f,
                visibleHeaderHeightPx = 180,
                activeGridTopScrollPx = 0,
                headerHeightPx = 300,
                suppressCollapsedHeaderInTopBar = false,
            ),
        )

        // 吸顶后随列表继续上滑 90px 同步上移，为后续作品让出顶栏区
        assertEquals(
            -210,
            resolveCollapsedProfileHeaderTopPx(
                topPaddingPx = 180,
                offsetPx = -300f,
                visibleHeaderHeightPx = 0,
                activeGridTopScrollPx = 90,
                headerHeightPx = 300,
                suppressCollapsedHeaderInTopBar = false,
            ),
        )

        // 首项完全滚出（Int.MAX_VALUE）时直接收在屏幕顶外，不得整数溢出
        assertEquals(
            -300,
            resolveCollapsedProfileHeaderTopPx(
                topPaddingPx = 180,
                offsetPx = -300f,
                visibleHeaderHeightPx = 0,
                activeGridTopScrollPx = Int.MAX_VALUE,
                headerHeightPx = 300,
                suppressCollapsedHeaderInTopBar = false,
            ),
        )

        // 切换至未滚动的新 Tab 且资料区已抑制在顶栏外：保持隐藏在屏外
        assertEquals(
            -300,
            resolveCollapsedProfileHeaderTopPx(
                topPaddingPx = 180,
                offsetPx = -300f,
                visibleHeaderHeightPx = 0,
                activeGridTopScrollPx = 0,
                headerHeightPx = 300,
                suppressCollapsedHeaderInTopBar = true,
            ),
        )
    }

    @Test
    fun `抑制态下拉展开时裁剪顶栏上方区域，普通态不裁剪`() {
        assertEquals(0, resolveProfileHeaderVisibleClipTopPx(180, 60, suppressCollapsedHeaderInTopBar = false))
        assertEquals(120, resolveProfileHeaderVisibleClipTopPx(180, 60, suppressCollapsedHeaderInTopBar = true))
        assertEquals(0, resolveProfileHeaderVisibleClipTopPx(180, 180, suppressCollapsedHeaderInTopBar = true))
    }

    @Test
    fun `内容裁剪仅在资料区展开期间生效，吸顶后放开让作品穿过顶栏`() {
        assertEquals(420, resolveContentClipTopPx(topPaddingPx = 180, visibleHeaderHeightPx = 240))
        assertEquals(0, resolveContentClipTopPx(topPaddingPx = 180, visibleHeaderHeightPx = 0))
    }

    @Test
    fun `顶部渐变模糊高度在资料区收起末段平滑延伸至吸顶 Tab 下沿`() {
        assertEquals(180, resolveBlurredBarHeightPx(topPaddingPx = 180, visibleHeaderHeightPx = 200, mainTabHeightPx = 100))
        assertEquals(220, resolveBlurredBarHeightPx(topPaddingPx = 180, visibleHeaderHeightPx = 60, mainTabHeightPx = 100))
        assertEquals(280, resolveBlurredBarHeightPx(topPaddingPx = 180, visibleHeaderHeightPx = 0, mainTabHeightPx = 100))
    }

    @Test
    fun `网格顶部滚出像素准确区分首项可见与已滚出两种状态`() {
        assertEquals(0, resolveGridTopScrollPx(0, 0, isVisibleItemsEmpty = true, firstItemOffsetY = null))
        assertEquals(45, resolveGridTopScrollPx(0, 45, isVisibleItemsEmpty = true, firstItemOffsetY = null))
        assertEquals(Int.MAX_VALUE, resolveGridTopScrollPx(3, 12, isVisibleItemsEmpty = true, firstItemOffsetY = null))
        assertEquals(72, resolveGridTopScrollPx(0, 72, isVisibleItemsEmpty = false, firstItemOffsetY = -72))
        assertEquals(Int.MAX_VALUE, resolveGridTopScrollPx(2, 20, isVisibleItemsEmpty = false, firstItemOffsetY = null))
    }

    @Test
    fun `切换 Tab 或返回详情页时同步顶栏模糊 contentOffset`() {
        // 完全在顶部展开时归零
        assertEquals(
            0f,
            resolveUserDetailContentOffset(
                currentContentOffset = -200f,
                collapseOffsetPx = 0f,
                visibleHeaderHeightPx = 300,
                isFullyExpanded = true,
                isCurrentListAtTop = true,
                suppressCollapsedHeaderInTopBar = false,
                fadeThresholdPx = 144f,
            ),
            0.001f,
        )

        // 切到未滚动新 Tab 且资料区已抑制时归零
        assertEquals(
            0f,
            resolveUserDetailContentOffset(
                currentContentOffset = -400f,
                collapseOffsetPx = -300f,
                visibleHeaderHeightPx = 0,
                isFullyExpanded = false,
                isCurrentListAtTop = true,
                suppressCollapsedHeaderInTopBar = true,
                fadeThresholdPx = 144f,
            ),
            0.001f,
        )

        // 在顶部仅折叠 30px 时不直接跳满阈值，保持渐进淡入
        assertEquals(
            -30f,
            resolveUserDetailContentOffset(
                currentContentOffset = 0f,
                collapseOffsetPx = -30f,
                visibleHeaderHeightPx = 270,
                isFullyExpanded = false,
                isCurrentListAtTop = true,
                suppressCollapsedHeaderInTopBar = false,
                fadeThresholdPx = 144f,
            ),
            0.001f,
        )

        // 切回已向下滚动的 Tab 时立即恢复模糊阈值
        assertEquals(
            -144f,
            resolveUserDetailContentOffset(
                currentContentOffset = 0f,
                collapseOffsetPx = -300f,
                visibleHeaderHeightPx = 0,
                isFullyExpanded = false,
                isCurrentListAtTop = false,
                suppressCollapsedHeaderInTopBar = false,
                fadeThresholdPx = 144f,
            ),
            0.001f,
        )
    }
}
