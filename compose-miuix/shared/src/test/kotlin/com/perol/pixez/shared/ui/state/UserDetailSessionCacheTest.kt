package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.Profile
import com.perol.pixez.shared.data.model.ProfilePublicity
import com.perol.pixez.shared.data.model.UserDetail
import com.perol.pixez.shared.data.model.Workspace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class UserDetailSessionCacheTest {

    @Test
    fun `切换会话后用户详情不能复用旧账号的作品和收藏分页`() {
        val state = UserDetailPageState()
        val session = UserDetailSessionIdentity("101", true)
        val detail = userDetail(101L)
        fun list() = IllustPagedListState({ error("unexpected fetch") }, { it }, { 0 })
        state.cacheUserDetail(session, detail)
        val works = list()
        state.works = works
        state.publicBookmarks = list()
        state.privateBookmarks = list()
        state.bookmarksScroll = GridScrollPosition(12, 45)
        state.worksScroll = GridScrollPosition(9, 10)
        state.headerCollapseOffsetPx = -36f

        state.cacheUserDetail(session, detail)
        assertSame(works, state.works)
        assertEquals(12, state.bookmarksScroll.index)

        state.cacheUserDetail(UserDetailSessionIdentity("202", true), detail)
        assertNull(state.works)
        assertNull(state.publicBookmarks)
        assertNull(state.privateBookmarks)
        assertEquals(GridScrollPosition.Zero, state.bookmarksScroll)
        assertEquals(GridScrollPosition.Zero, state.worksScroll)
        assertEquals(0f, state.headerCollapseOffsetPx)

        state.privateBookmarks = list()
        state.cacheUserDetail(UserDetailSessionIdentity("202", false), detail)
        assertNull(state.privateBookmarks)
    }

    @Test
    fun `cached user detail is only reusable for the account and login state that loaded it`() {
        val pageState = UserDetailPageState()
        val accountA = UserDetailSessionIdentity(accountUserId = "101", isLoggedIn = true)
        val accountB = UserDetailSessionIdentity(accountUserId = "202", isLoggedIn = true)
        val loggedOut = UserDetailSessionIdentity(accountUserId = null, isLoggedIn = false)
        val accountADetail = userDetail(101L)

        pageState.cacheUserDetail(accountA, accountADetail)

        assertSame(accountADetail, pageState.userDetailFor(accountA))
        assertNull(pageState.userDetailFor(accountB), "account B must not display or fall back to account A detail")
        assertNull(pageState.userDetailFor(loggedOut), "logout must not reuse the previous account session detail")

        val accountBDetail = userDetail(202L)
        pageState.cacheUserDetail(accountB, accountBDetail)

        assertSame(accountBDetail, pageState.userDetailFor(accountB))
        assertNull(pageState.userDetailFor(accountA), "a newer session cache must replace the prior session cache")
    }

    private fun userDetail(userId: Long): UserDetail = UserDetail(
        user = IllustUser(
            id = userId,
            name = "User $userId",
            account = "user_$userId",
            profileImageUrls = IllustProfileImageUrls(medium = "https://example.com/$userId.jpg"),
            isFollowed = userId == 101L,
        ),
        profile = Profile(isPremium = false, isUsingCustomProfileImage = false),
        profilePublicity = ProfilePublicity(
            gender = "",
            region = "",
            birthDay = "",
            birthYear = "",
            job = "",
            pawoo = false,
        ),
        workspace = Workspace(),
    )
}
