package com.perol.pixez.shared.ui.state

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 推荐/动态列表的账号迁移算子：区分「返回页面后账号尚未读回」与真正的切号。
 */
class FeedAccountTransitionTest {

    @Test
    fun `返回页面时登录态已恢复但账号尚未读回必须等待而不是切号重置`() {
        assertEquals(
            FeedAccountTransition.Wait,
            resolveFeedAccountTransition(
                isLoggedIn = true,
                currentAccountId = null,
                loadedAccountId = "100",
                accountResolved = true,
            ),
            "账号异步读回期间不得触发列表重置",
        )
        assertEquals(
            FeedAccountTransition.Wait,
            resolveFeedAccountTransition(
                isLoggedIn = null,
                currentAccountId = null,
                loadedAccountId = null,
                accountResolved = false,
            ),
            "登录态未决时必须等待",
        )
    }

    @Test
    fun `首次解析账号只建立基线，相同账号保持列表，不同账号才重置`() {
        assertEquals(
            FeedAccountTransition.Initialize,
            resolveFeedAccountTransition(
                isLoggedIn = true,
                currentAccountId = "100",
                loadedAccountId = null,
                accountResolved = false,
            ),
            "首次解析账号应只建立基线",
        )
        assertEquals(
            FeedAccountTransition.Keep,
            resolveFeedAccountTransition(
                isLoggedIn = true,
                currentAccountId = "100",
                loadedAccountId = "100",
                accountResolved = true,
            ),
            "同一账号返回页面时必须保持列表",
        )
        assertEquals(
            FeedAccountTransition.Switch,
            resolveFeedAccountTransition(
                isLoggedIn = true,
                currentAccountId = "200",
                loadedAccountId = "100",
                accountResolved = true,
            ),
            "真正切号时必须重置列表",
        )
        assertEquals(
            FeedAccountTransition.Switch,
            resolveFeedAccountTransition(
                isLoggedIn = false,
                currentAccountId = null,
                loadedAccountId = "100",
                accountResolved = true,
            ),
            "登出后必须清空上一账号列表",
        )
    }
}
