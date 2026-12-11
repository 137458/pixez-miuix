package com.perol.pixez.shared.ui.navigation.animation

import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.stack.animation.isFront
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [resolveCardExpandFrame] 的方向换算验证。
 *
 * Decompose 的 `StackAnimator` 对四种方向给出不同符号的 factor（见 `StackAnimator.kt` 文档）：
 * - `ENTER_FRONT`：1F -> 0F（push 时新顶层页面入场）
 * - `EXIT_FRONT`：0F -> 1F（pop 时原顶层页面离场）
 * - `ENTER_BACK`：-1F -> 0F（pop 时被覆盖的页面重新回到前台）
 * - `EXIT_BACK`：0F -> -1F（push 时原顶层页面退到后台）
 *
 * 换算必须让作品卡片的「展开度」始终从 0（收缩在卡片内）单调走到 1（铺满容器），
 * 一旦符号或方向搞反，就会出现详情页从整屏缩回卡片、返回时反向弹出等明显缺陷。
 * 因此这里逐一锁定四种方向的起点、终点与单调性。
 */
class CardExpandFrameTest {

    @Test
    fun `push 入场页面从卡片收缩态展开到铺满`() {
        val start = resolveCardExpandFrame(Direction.ENTER_FRONT, factor = 1f, isTopLayer = Direction.ENTER_FRONT.isFront)
        val end = resolveCardExpandFrame(Direction.ENTER_FRONT, factor = 0f, isTopLayer = Direction.ENTER_FRONT.isFront)

        assertClose(0f, start.expansion)
        assertClose(1f, end.expansion)
        assertTrue(start.isTopLayer)
    }

    @Test
    fun `push 退到后台的页面铺满状态保持不动并以遮罩描述纵深`() {
        val start = resolveCardExpandFrame(Direction.EXIT_BACK, factor = 0f, isTopLayer = Direction.EXIT_BACK.isFront)
        val end = resolveCardExpandFrame(Direction.EXIT_BACK, factor = -1f, isTopLayer = Direction.EXIT_BACK.isFront)

        assertClose(0f, start.expansion)
        assertClose(1f, end.expansion)
        assertTrue(!start.isTopLayer)
    }

    @Test
    fun `pop 离场的顶层页面从铺满收缩回卡片`() {
        val start = resolveCardExpandFrame(Direction.EXIT_FRONT, factor = 0f, isTopLayer = Direction.EXIT_FRONT.isFront)
        val end = resolveCardExpandFrame(Direction.EXIT_FRONT, factor = 1f, isTopLayer = Direction.EXIT_FRONT.isFront)

        assertClose(1f, start.expansion)
        assertClose(0f, end.expansion)
        assertTrue(start.isTopLayer)
    }

    @Test
    fun `pop 重新回到前台的页面按顶层展开度从铺满回到卡片收缩态`() {
        // pop 起手时离场的详情页铺满容器，该层无遮罩；pop 结束时详情页已收回卡片，遮罩最强。
        val start = resolveCardExpandFrame(Direction.ENTER_BACK, factor = -1f, isTopLayer = Direction.ENTER_BACK.isFront)
        val end = resolveCardExpandFrame(Direction.ENTER_BACK, factor = 0f, isTopLayer = Direction.ENTER_BACK.isFront)

        assertClose(1f, start.expansion)
        assertClose(0f, end.expansion)
        assertTrue(!start.isTopLayer)
    }

    @Test
    fun `同一时刻两种方向算出的展开度一致避免两层页面错位`() {
        // push：animationState 从 1 走到 0，入场层 factor = a，退场层 factor = a - 1。
        for (step in 0..10) {
            val a = 1f - step / 10f
            val entering = resolveCardExpandFrame(Direction.ENTER_FRONT, factor = a, isTopLayer = Direction.ENTER_FRONT.isFront)
            val exiting = resolveCardExpandFrame(Direction.EXIT_BACK, factor = a - 1f, isTopLayer = Direction.EXIT_BACK.isFront)
            assertClose(entering.expansion, exiting.expansion)
        }
        // pop：入场层 factor = -a，离场层 factor = 1 - a。
        for (step in 0..10) {
            val a = 1f - step / 10f
            val entering = resolveCardExpandFrame(Direction.ENTER_BACK, factor = -a, isTopLayer = Direction.ENTER_BACK.isFront)
            val exiting = resolveCardExpandFrame(Direction.EXIT_FRONT, factor = 1f - a, isTopLayer = Direction.EXIT_FRONT.isFront)
            assertClose(entering.expansion, exiting.expansion)
        }
    }

    @Test
    fun `展开度被钳制在 0 到 1 之间避免负圆角`() {
        // factor 超出各自方向的理论区间时，展开度必须钳制而不是溢出。
        val belowZero = resolveCardExpandFrame(Direction.EXIT_BACK, factor = 1.4f, isTopLayer = Direction.EXIT_BACK.isFront)
        val aboveOne = resolveCardExpandFrame(Direction.ENTER_BACK, factor = -1.4f, isTopLayer = Direction.ENTER_BACK.isFront)

        assertClose(0f, belowZero.expansion)
        assertClose(1f, aboveOne.expansion)
    }

    @Test
    fun `预测性返回手势进度换算为顶层页面展开度`() {
        // 手势刚开始（progress = 0）时详情页铺满，拖到底（progress = 1）时收进卡片。
        assertClose(1f, predictiveBackCardExpandExpansion(progress = 0f))
        assertClose(0.4f, predictiveBackCardExpandExpansion(progress = 0.6f))
        assertClose(0f, predictiveBackCardExpandExpansion(progress = 1f))
        assertClose(1f, predictiveBackCardExpandExpansion(progress = -0.2f))
        assertClose(0f, predictiveBackCardExpandExpansion(progress = 1.3f))
    }

    @Test
    fun `容器页收缩末段叠加卡片底色避免灰卡落到白行`() {
        // 铺满时页面保持自身 surface 背景；收缩到来源行卡片大小时完全使用卡片色。
        assertClose(0f, cardExpandCollapsedCardTintAlpha(1f))
        assertClose(0f, cardExpandCollapsedCardTintAlpha(0.24f))
        assertClose(1f, cardExpandCollapsedCardTintAlpha(0.04f))
        assertClose(1f, cardExpandCollapsedCardTintAlpha(0f))

        val middle = cardExpandCollapsedCardTintAlpha(0.14f)
        assertTrue(middle > 0f && middle < 1f, "过渡区间应存在中间值，实际 $middle")
    }

    @Test
    fun `卡片底色覆盖强度随展开度单调递减`() {
        val samples = listOf(0f, 0.02f, 0.04f, 0.08f, 0.12f, 0.16f, 0.20f, 0.24f, 0.5f, 1f)
        samples.zipWithNext().forEach { (moreCollapsed, moreExpanded) ->
            assertTrue(
                cardExpandCollapsedCardTintAlpha(moreCollapsed) >= cardExpandCollapsedCardTintAlpha(moreExpanded),
                "展开度 $moreCollapsed -> $moreExpanded 时覆盖强度不应上升",
            )
        }
    }

    @Test
    fun `四个方向的展开度端点保持一致避免出入口手感断层`() {
        val endpoints = listOf(
            Direction.ENTER_FRONT to (1f to 0f),
            Direction.EXIT_BACK to (0f to -1f),
            Direction.EXIT_FRONT to (0f to 1f),
            Direction.ENTER_BACK to (-1f to 0f),
        )

        endpoints.forEach { (direction, factors) ->
            val (factorAtStart, factorAtEnd) = factors
            val start = resolveCardExpandFrame(direction, factorAtStart, isTopLayer = direction.isFront).expansion
            val end = resolveCardExpandFrame(direction, factorAtEnd, isTopLayer = direction.isFront).expansion
            assertTrue(
                (start == 1f && end == 0f) || (start == 0f && end == 1f),
                "方向 $direction 的展开度端点应为 0 与 1 的组合，实际为 $start -> $end",
            )
        }
    }

    @Test
    fun `顶层内容不透明度只在展开起步的极窄窗口内淡入`() {
        assertClose(0f, cardExpandContentAlpha(0f))
        // 新增窗宽的中点（展开度 0.025）应为半透明
        assertTrue(cardExpandContentAlpha(0.025f) in 0.4f..0.6f)
        // 越过窗口后必须完全不透明：缓动「快起慢收」，长窗口会让缩小的详情页长时间半透明悬在列表之上形成拖影
        assertClose(1f, cardExpandContentAlpha(0.05f))
        assertClose(1f, cardExpandContentAlpha(0.2f))
        assertClose(1f, cardExpandContentAlpha(1f))
    }

    @Test
    fun `底层源卡片在顶层完全不透明之后才隐藏以消除半透明叠加时的白底透光闪烁`() {
        // 静止在卡片态（expansion = 0）时源卡片完全不透明
        assertClose(1f, cardExpandSourceCardAlpha(0f))
        // 在顶层淡入期间（0..0.05），底层源卡片必须保持 1.0 不透明，
        // 使 Porter-Duff SRC_OVER 合成不透明度 1 - (1 - sourceAlpha) * (1 - contentAlpha) 恒等于 1.0，
        // 彻底避免两层同时半透明（0.5 + 0.5 合成后仅 0.75）导致列表浅色底板透出闪烁。
        for (step in 0..20) {
            val expansion = step / 400f
            val contentAlpha = cardExpandContentAlpha(expansion)
            val sourceAlpha = cardExpandSourceCardAlpha(expansion)
            val combinedOpacity = 1f - (1f - sourceAlpha) * (1f - contentAlpha)
            assertClose(
                expected = 1f,
                actual = combinedOpacity,
                epsilon = 1e-4f,
            )
        }
        // 顶层完全不透明并遮盖源卡片后（expansion >= 0.12），源卡片必须完全隐藏（alpha = 0）以消除移动过程中的双卡重影
        assertClose(0f, cardExpandSourceCardAlpha(0.12f))
        assertClose(0f, cardExpandSourceCardAlpha(0.30f))
        assertClose(0f, cardExpandSourceCardAlpha(0.85f))
        // 完全铺满（expansion = 1）后动画结束，恢复为 1f 以便后续页面静态绘制不受干扰
        assertClose(1f, cardExpandSourceCardAlpha(1f))
    }

    @Test
    fun `底层遮罩随顶层展开度同步加深并在收回时完全透明避免闪跳`() {
        assertClose(0f, cardExpandScrimAlpha(0f, maxAlpha = 0.24f))
        assertClose(0.12f, cardExpandScrimAlpha(0.5f, maxAlpha = 0.24f))
        assertClose(0.24f, cardExpandScrimAlpha(1f, maxAlpha = 0.24f))
    }

    @Test
    fun `详情页非图片附属控件在收缩前段快速淡出避免横图与方图拖出白底文字尾迹`() {
        // 铺满时完全不透明
        assertClose(1f, cardExpandDetailChromeAlpha(1f))
        // 0.65..1.0 区间内线性过渡（中点 0.825 对应 alpha 0.5）
        assertClose(0.5f, cardExpandDetailChromeAlpha(0.825f))
        // 收缩至 0.65 及以下时完全隐藏，使收缩中后段仅保留干净封面图归位
        assertClose(0f, cardExpandDetailChromeAlpha(0.65f))
        assertClose(0f, cardExpandDetailChromeAlpha(0.30f))
        assertClose(0f, cardExpandDetailChromeAlpha(0f))
    }

    /**
     * 换算结果为浮点加减，按 [EPSILON] 容差比较，避免表示误差导致的假失败。
     */
    private fun assertClose(expected: Float, actual: Float, epsilon: Float = EPSILON) {
        assertEquals(expected, actual, epsilon)
    }

    private companion object {
        const val EPSILON = 1e-5f
    }
}
