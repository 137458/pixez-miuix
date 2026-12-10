package com.perol.pixez.shared.ui.navigation.animation.system

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 系统窗口转场来源位图尺寸上限：超长卡片必须回退应用内动画。 */
class SystemCardSourceSizePolicyTest {

    @Test
    fun `常规卡片尺寸允许系统转场`() {
        assertTrue(isSystemCardSourceSizeSupported(width = 540, height = 720))
        assertTrue(isSystemCardSourceSizeSupported(width = 4096, height = 1024))
    }

    @Test
    fun `超长或非法尺寸拒绝系统转场`() {
        assertFalse(isSystemCardSourceSizeSupported(width = 0, height = 720))
        assertFalse(isSystemCardSourceSizeSupported(width = 540, height = 0))
        assertFalse(isSystemCardSourceSizeSupported(width = 4097, height = 720))
        assertFalse(isSystemCardSourceSizeSupported(width = 540, height = 16384))
        assertFalse(isSystemCardSourceSizeSupported(width = 4096, height = 4097))
        assertFalse(isSystemCardSourceSizeSupported(width = 4096, height = 4096))
    }
}
