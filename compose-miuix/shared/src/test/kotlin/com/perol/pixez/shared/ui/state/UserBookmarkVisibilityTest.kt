package com.perol.pixez.shared.ui.state

import kotlin.test.Test
import kotlin.test.assertEquals

/** 收藏可见性：非本人主页不得出现私密收藏入口。 */
class UserBookmarkVisibilityTest {

    @Test
    fun `本人主页保留公开与私密两个入口`() {
        assertEquals(2, visibleBookmarkRestrictCount(isCurrentUser = true))
        assertEquals(0, sanitizeBookmarkRestrictIndex(isCurrentUser = true, index = 0))
        assertEquals(1, sanitizeBookmarkRestrictIndex(isCurrentUser = true, index = 1))
        assertEquals(1, sanitizeBookmarkRestrictIndex(isCurrentUser = true, index = 9))
        assertEquals(0, sanitizeBookmarkRestrictIndex(isCurrentUser = true, index = -1))
    }

    @Test
    fun `他人主页只保留公开入口并强制收敛到公开`() {
        assertEquals(1, visibleBookmarkRestrictCount(isCurrentUser = false))
        assertEquals(0, sanitizeBookmarkRestrictIndex(isCurrentUser = false, index = 0))
        assertEquals(0, sanitizeBookmarkRestrictIndex(isCurrentUser = false, index = 1))
        assertEquals(0, sanitizeBookmarkRestrictIndex(isCurrentUser = false, index = 9))
    }
}
