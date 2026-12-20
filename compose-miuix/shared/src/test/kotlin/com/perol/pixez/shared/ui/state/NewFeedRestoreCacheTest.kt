package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.MetaSinglePage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 动态页按可见性筛选保存恢复快照，并在账号切换时清空旧快照。 */
class NewFeedRestoreCacheTest {

    private fun illust(id: Long): Illust = Illust(
        id = id,
        title = "Illust $id",
        type = "illust",
        imageUrls = ImageUrls(squareMedium = "", medium = "", large = ""),
        caption = "",
        restrict = 0,
        user = IllustUser(
            id = 1L,
            name = "Artist",
            account = "artist",
            profileImageUrls = IllustProfileImageUrls(medium = ""),
        ),
        tags = emptyList(),
        tools = emptyList(),
        createDate = "2026-12-19T00:00:00+09:00",
        pageCount = 1,
        width = 1000,
        height = 1000,
        sanityLevel = 2,
        xRestrict = 0,
        metaSinglePage = MetaSinglePage(originalImageUrl = ""),
        metaPages = emptyList(),
        totalView = 0,
        totalBookmarks = 0,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        totalComments = 0,
        illustAIType = 0,
        illustBookStyle = 0,
    )

    @Test
    fun `不同可见性筛选分别保存并覆盖各自快照`() {
        val cache = NewFeedRestoreCache()

        cache.update("all", listOf(illust(1L)), "allNext")
        cache.update("public", listOf(illust(2L)), null)

        assertEquals(listOf(1L), cache.get("all")?.illustIds)
        assertEquals("allNext", cache.get("all")?.nextUrl)
        assertEquals(listOf(2L), cache.get("public")?.illustIds)
        assertNull(cache.get("public")?.nextUrl)
        assertNull(cache.get("private"))
    }

    @Test
    fun `账号切换清空全部动态快照`() {
        val cache = NewFeedRestoreCache()
        cache.update("all", listOf(illust(1L)), null)
        cache.update("private", listOf(illust(2L)), null)

        cache.clear()

        assertNull(cache.get("all"))
        assertNull(cache.get("private"))
    }
}
