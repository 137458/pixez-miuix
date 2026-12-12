package com.perol.pixez.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [ViewerDismissController] 单测：详情页的根返回拦截器与页面级返回处理通过它把返回转交给
 * 看图器的回落动画，只有看图器不在组合时调用方才直接移除浮层。
 */
class ViewerDismissControllerTest {

    @Test
    fun `无看图器注册时请求退场返回 false 交由调用方兜底关闭`() {
        val controller = ViewerDismissController()

        assertFalse(controller.hasViewer)
        assertFalse(controller.requestDismiss())
    }

    @Test
    fun `注册后请求退场转交看图器动画且注销后不再转交`() {
        val controller = ViewerDismissController()
        var animatedDismissCount = 0

        val token = controller.register { animatedDismissCount++ }

        assertTrue(controller.hasViewer)
        assertTrue(controller.requestDismiss())
        assertTrue(controller.requestDismiss())
        assertEquals(2, animatedDismissCount, "每次返回都应触发看图器的动画退场")

        controller.unregister(token)

        assertFalse(controller.hasViewer)
        assertFalse(controller.requestDismiss())
        assertEquals(2, animatedDismissCount, "注销后不得再回调已移除的看图器")
    }

    @Test
    fun `过期令牌不会清掉后注册的看图器回调`() {
        val controller = ViewerDismissController()
        var staleCount = 0
        var freshCount = 0

        val stale = controller.register { staleCount++ }
        val fresh = controller.register { freshCount++ }
        controller.unregister(stale)

        assertTrue(controller.hasViewer)
        assertTrue(controller.requestDismiss())
        assertEquals(0, staleCount)
        assertEquals(1, freshCount)

        controller.unregister(fresh)

        assertFalse(controller.hasViewer)
        assertFalse(controller.requestDismiss())
        assertEquals(1, freshCount)
    }
}
