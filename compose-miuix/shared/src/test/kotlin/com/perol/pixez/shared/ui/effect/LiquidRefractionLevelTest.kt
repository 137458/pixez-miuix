package com.perol.pixez.shared.ui.effect

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 守护「液态折射强度」档位 → 渲染参数映射：
 * 档位语义固定为 0 弱(16dp) / 1 标准(24dp) / 2 强(36dp，默认) / 3 超强(48dp) / 4 极致(64dp)，
 * 越界值必须收敛到 0..4，且 Blur 兜底半径与折射半径按同一比例缩放。
 */
class LiquidRefractionLevelTest {

    @Test
    fun `five levels map to documented refraction radius`() {
        assertEquals(16f, LiquidRefractionLevel.refractionRadiusDp(0), "0 档应为 16dp")
        assertEquals(24f, LiquidRefractionLevel.refractionRadiusDp(1), "1 档应为 24dp")
        assertEquals(36f, LiquidRefractionLevel.refractionRadiusDp(2), "2 档应为 36dp")
        assertEquals(48f, LiquidRefractionLevel.refractionRadiusDp(3), "3 档应为 48dp")
        assertEquals(64f, LiquidRefractionLevel.refractionRadiusDp(4), "4 档应为 64dp")
    }

    @Test
    fun `default level is 2 and bounds are 0 to 4`() {
        assertEquals(2, LiquidRefractionLevel.DEFAULT_LEVEL)
        assertEquals(0, LiquidRefractionLevel.MIN_LEVEL)
        assertEquals(4, LiquidRefractionLevel.MAX_LEVEL)
        assertEquals(36f, LiquidRefractionLevel.refractionRadiusDp(LiquidRefractionLevel.DEFAULT_LEVEL))
    }

    @Test
    fun `out of range levels clamp to nearest level`() {
        // 下界越界：负数与 Int.MIN_VALUE 收敛到 0 档
        assertEquals(0, LiquidRefractionLevel.coerceLevel(-1))
        assertEquals(0, LiquidRefractionLevel.coerceLevel(-100))
        assertEquals(0, LiquidRefractionLevel.coerceLevel(Int.MIN_VALUE))
        assertEquals(16f, LiquidRefractionLevel.refractionRadiusDp(-1))
        assertEquals(16f, LiquidRefractionLevel.refractionRadiusDp(Int.MIN_VALUE))
        // 上界越界：5、99 与 Int.MAX_VALUE 收敛到 4 档
        assertEquals(4, LiquidRefractionLevel.coerceLevel(5))
        assertEquals(4, LiquidRefractionLevel.coerceLevel(99))
        assertEquals(4, LiquidRefractionLevel.coerceLevel(Int.MAX_VALUE))
        assertEquals(64f, LiquidRefractionLevel.refractionRadiusDp(5))
        assertEquals(64f, LiquidRefractionLevel.refractionRadiusDp(Int.MAX_VALUE))
        // 边界内取值不被改写
        assertEquals(3, LiquidRefractionLevel.coerceLevel(3))
    }

    @Test
    fun `scale is relative to the default level`() {
        assertEquals(1f, LiquidRefractionLevel.refractionScale(LiquidRefractionLevel.DEFAULT_LEVEL), 1e-6f)
        assertEquals(16f / 36f, LiquidRefractionLevel.refractionScale(0), 1e-6f)
        assertEquals(24f / 36f, LiquidRefractionLevel.refractionScale(1), 1e-6f)
        assertEquals(48f / 36f, LiquidRefractionLevel.refractionScale(3), 1e-6f)
        assertEquals(64f / 36f, LiquidRefractionLevel.refractionScale(4), 1e-6f)
        // 越界档位同样收敛
        assertEquals(16f / 36f, LiquidRefractionLevel.refractionScale(-7), 1e-6f)
        assertEquals(64f / 36f, LiquidRefractionLevel.refractionScale(42), 1e-6f)
    }

    @Test
    fun `blur fallback radius scales with level for two differentiated base radii`() {
        // 第一组：悬浮底栏 Blur 兜底基础半径 25dp
        assertEquals(25f * 16f / 36f, LiquidRefractionLevel.scaledBlurDp(25f, 0), 1e-4f)
        assertEquals(25f, LiquidRefractionLevel.scaledBlurDp(25f, 2), 1e-4f)
        assertEquals(25f * 64f / 36f, LiquidRefractionLevel.scaledBlurDp(25f, 4), 1e-4f)
        // 第二组：通用毛玻璃基础半径 20dp 与液态玻璃预模糊 4dp
        assertEquals(20f * 24f / 36f, LiquidRefractionLevel.scaledBlurDp(20f, 1), 1e-4f)
        assertEquals(4f * 48f / 36f, LiquidRefractionLevel.scaledBlurDp(4f, 3), 1e-4f)
        // 越界档位不产生 0 或负半径（避免 blur 半径非法导致空白）
        assertTrue(LiquidRefractionLevel.scaledBlurDp(25f, -3) > 0f)
        assertTrue(LiquidRefractionLevel.scaledBlurDp(25f, 9) > 0f)
    }

    @Test
    fun `refraction radius is strictly increasing across levels`() {
        val radii = (LiquidRefractionLevel.MIN_LEVEL..LiquidRefractionLevel.MAX_LEVEL)
            .map { LiquidRefractionLevel.refractionRadiusDp(it) }
        assertEquals(5, radii.size)
        radii.zipWithNext().forEach { (lower, higher) ->
            assertTrue(higher > lower, "档位越高折射半径必须越大：$radii")
        }
    }
}
