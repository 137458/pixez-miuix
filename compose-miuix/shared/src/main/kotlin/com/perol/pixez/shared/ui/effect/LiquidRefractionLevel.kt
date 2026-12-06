// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.perol.pixez.shared.ui.effect

/**
 * 「液态折射强度」档位 → 渲染参数的纯映射（不依赖 Android / Compose 运行时，供渲染层与单元测试共用）。
 *
 * 档位语义沿用设置仓储的原 KDoc：
 * 0 弱 (16dp) / 1 标准 (24dp) / 2 强 (36dp，默认) / 3 超强 (48dp) / 4 极致 (64dp)。
 *
 * 消费点：
 * - [refractionRadiusDp]：液态玻璃路径 `lens(refractionHeight, refractionAmount)` 的折射半径（dp）；
 * - [refractionScale]：相对默认档的比例，用于按比例缩放既有常量（指示器滑块等）；
 * - [scaledBlurDp]：无 RuntimeShader 时 Blur 兜底路径按同一比例缩放模糊半径。
 *
 * 越界档位一律收敛到 0..4，映射结果恒为正数，不会产生非法（0 / 负）折射或模糊半径。
 */
object LiquidRefractionLevel {
    /** 最低档位。 */
    const val MIN_LEVEL = 0

    /** 最高档位。 */
    const val MAX_LEVEL = 4

    /** 默认档位（强，36dp）。 */
    const val DEFAULT_LEVEL = 2

    /** 各档位折射半径（dp），索引即档位。 */
    private val REFRACTION_RADIUS_DP = floatArrayOf(16f, 24f, 36f, 48f, 64f)

    /** 越界档位收敛到 0..4。 */
    fun coerceLevel(level: Int): Int = level.coerceIn(MIN_LEVEL, MAX_LEVEL)

    /** 档位 → 折射半径（dp）。 */
    fun refractionRadiusDp(level: Int): Float = REFRACTION_RADIUS_DP[coerceLevel(level)]

    /** 档位 → 相对默认档的缩放比例（默认档为 1f）。 */
    fun refractionScale(level: Int): Float = refractionRadiusDp(level) / REFRACTION_RADIUS_DP[DEFAULT_LEVEL]

    /** Blur 兜底路径：按档位比例缩放基础模糊半径（dp）。 */
    fun scaledBlurDp(baseBlurDp: Float, level: Int): Float = baseBlurDp * refractionScale(level)
}
