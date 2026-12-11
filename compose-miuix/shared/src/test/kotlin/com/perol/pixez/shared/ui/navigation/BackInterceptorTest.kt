package com.perol.pixez.shared.ui.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackInterceptorTest {

    @Test
    fun `no handler means back is not consumed`() {
        val holder = BackInterceptorHolder()

        assertFalse(holder.isActive)
        assertFalse(holder.handleBack())
    }

    @Test
    fun `registered handler consumes back and unregister restores navigation`() {
        val holder = BackInterceptorHolder()
        var closeCount = 0

        val token = holder.register {
            closeCount += 1
            true
        }

        assertTrue(holder.isActive)
        assertTrue(holder.handleBack())
        assertTrue(holder.handleBack())
        assertTrue(closeCount == 2)

        holder.unregister(token)
        assertFalse(holder.isActive)
        assertFalse(holder.handleBack())
        assertTrue(closeCount == 2)
    }

    @Test
    fun `stale token does not clear a newer handler`() {
        val holder = BackInterceptorHolder()
        val stale = holder.register { false }
        holder.register { true }

        holder.unregister(stale)

        assertTrue(holder.isActive)
        assertTrue(holder.handleBack())
    }
}
