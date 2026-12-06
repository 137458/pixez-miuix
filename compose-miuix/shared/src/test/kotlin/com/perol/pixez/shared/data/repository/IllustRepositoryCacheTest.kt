package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import io.ktor.client.HttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 高-5 后的仓库内存缓存测试：仓库只存原始数据缓存（作品 LRU / 推荐响应），
 * 跨页恢复快照已移至 ui/state 的恢复缓存（见 IllustFeedRestoreCacheTest / RankingFeedRestoreCacheTest）；
 * Spotlight 缓存随中-7 拆分迁至 PixivisionRepositoryTest。
 */
class IllustRepositoryCacheTest {

    private fun createRepository(): IllustRepository {
        val dummyClient = HttpClient()
        return IllustRepository(
            apiClient = dummyClient,
            settingsRepository = SettingsRepository(InMemorySettings()),
        )
    }

    private fun createSampleIllust(id: Long): Illust = Illust(
        id = id,
        title = "Test $id",
        type = "illust",
        imageUrls = com.perol.pixez.shared.data.model.ImageUrls(squareMedium = "", medium = "", large = ""),
        caption = "Caption",
        restrict = 0,
        user = com.perol.pixez.shared.data.model.IllustUser(
            id = 1L,
            name = "User",
            account = "user",
            profileImageUrls = com.perol.pixez.shared.data.model.IllustProfileImageUrls(""),
        ),
        tags = emptyList(),
        tools = emptyList(),
        createDate = "2026-01-01",
        pageCount = 1,
        width = 1000,
        height = 1000,
        sanityLevel = 2,
        xRestrict = 0,
        series = null,
        metaSinglePage = com.perol.pixez.shared.data.model.MetaSinglePage(null),
        metaPages = emptyList(),
        totalView = 100,
        totalBookmarks = 10,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        totalComments = 0,
        illustAIType = 0,
        illustBookStyle = 0,
    )

    @Test
    fun cacheIllustRoundTripsById() = runTest {
        val repo = createRepository()
        assertNull(repo.getCachedIllust(101L))

        repo.cacheIllust(createSampleIllust(101L))

        assertEquals(101L, repo.getCachedIllust(101L)?.id)
        assertNull(repo.getCachedIllust(102L), "未缓存的 ID 读回为 null")
    }

    @Test
    fun clearMemoryCacheEvictsIllustCache() = runTest {
        val repo = createRepository()
        repo.cacheIllust(createSampleIllust(201L))
        assertEquals(201L, repo.getCachedIllust(201L)?.id)

        repo.clearMemoryCache()

        assertNull(repo.getCachedIllust(201L), "清内存缓存必须连插画 LRU 一并失效（缓存清理缺失修复）")
    }
}
