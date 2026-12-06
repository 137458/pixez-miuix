package com.perol.pixez.shared.ui.screens

import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 收藏标签写入入口与小组件「动态」数据源契约。
 *
 * 写入语义：详情页长按标签 chip → 菜单（屏蔽 / 收藏标签）→ 收藏标签把标签名写入
 * [SettingsRepository.bookTagList]，已存在则忽略（去重），原有顺序不变。
 * 小组件语义：「动态」统一走关注用户新作，存储值 follow_illust，不再复用日榜。
 */
class BookTagWriteEntryTest {

    @Test
    fun `收藏标签写入去重并保持原有顺序`() {
        assertEquals(listOf("landscape", "portrait"), appendBookTag(listOf("landscape"), "portrait"))
        assertEquals(listOf("portrait", "landscape"), appendBookTag(listOf("portrait"), "landscape"))
        assertEquals(listOf("a", "b", "c"), appendBookTag(listOf("a", "b"), "c"))
        assertEquals(listOf("landscape"), appendBookTag(listOf("landscape"), "landscape"))
        assertEquals(listOf("a", "b"), appendBookTag(listOf("a", "b"), "a"))
        assertEquals(listOf("only"), appendBookTag(emptyList(), "only"))
    }

    @Test
    fun `重复收藏同一标签不改变列表`() {
        val once = appendBookTag(listOf("a"), "b")
        val twice = appendBookTag(once, "b")
        assertEquals(once, twice)
        assertEquals(2, twice.size)
    }

    @Test
    fun `收藏标签写入 settingsRepository 后可读回且去重保序`() {
        val settings = SettingsRepository(InMemorySettings())
        assertEquals(emptyList(), settings.bookTagList)

        settings.bookTagList = appendBookTag(settings.bookTagList, "landscape")
        settings.bookTagList = appendBookTag(settings.bookTagList, "landscape")
        settings.bookTagList = appendBookTag(settings.bookTagList, "portrait")
        settings.bookTagList = appendBookTag(settings.bookTagList, "landscape")

        assertEquals(listOf("landscape", "portrait"), settings.bookTagList)
    }

    @Test
    fun `两皮肤详情页标签长按菜单提供屏蔽与收藏标签并写入 bookTagList`() {
        val miuixChip = locateSharedSourceFile("ui/screens/IllustDetailInfoSection.kt").readText()
        assertTrue(miuixChip.contains("combinedClickable("), "MIUIX 标签 chip 必须支持长按")
        assertTrue(miuixChip.contains("WindowBottomSheet("), "MIUIX 标签长按菜单必须走 WindowBottomSheet")
        assertTrue(miuixChip.contains("strings.menuBanTag"), "MIUIX 菜单必须提供屏蔽标签项")
        assertTrue(miuixChip.contains("strings.settingBookTags"), "MIUIX 菜单必须提供收藏标签项")

        val miuixScreen = locateSharedSourceFile("ui/screens/IllustDetailScreen.kt").readText()
        assertTrue(miuixScreen.contains("bookTagList = appendBookTag("), "MIUIX 详情页必须写入 bookTagList")
        assertTrue(miuixScreen.contains("insertBanTag("), "MIUIX 详情页必须接入屏蔽标签写入")

        val couiChip = locateSharedSourceFile("ui/coui/component/CouiChip.kt").readText()
        assertTrue(couiChip.contains("onLongClick"), "COUI 标签 chip 必须支持长按")

        val couiScreen = locateSharedSourceFile("ui/coui/page/CouiIllustDetailScreen.kt").readText()
        assertTrue(couiScreen.contains("couiMenuAnchor("), "COUI 标签长按菜单必须走官方锚点菜单")
        assertTrue(couiScreen.contains("strings.menuBanTag"), "COUI 菜单必须提供屏蔽标签项")
        assertTrue(couiScreen.contains("strings.settingBookTags"), "COUI 菜单必须提供收藏标签项")
        assertTrue(couiScreen.contains("bookTagList = appendBookTag("), "COUI 详情页必须写入 bookTagList")
        assertTrue(couiScreen.contains("insertBanTag("), "COUI 详情页必须接入屏蔽标签写入")
    }

    @Test
    fun `小组件动态数据源统一走关注用户新作`() {
        val source = locateSharedSourceFile("data/repository/WidgetRepository.kt").readText()
        assertFalse(
            source.contains("\"news\" -> illustRepo.getRanking"),
            "news 不得再映射到日榜",
        )
        assertTrue(
            source.contains("\"follow_illust\", \"news\", \"follow\" -> illustRepo.getFollowIllusts()"),
            "follow_illust / news / follow 必须全部走关注用户新作",
        )
    }

    @Test
    fun `MIUIX 小组件设置页只保留一个动态选项`() {
        val source = locateSharedSourceFile("ui/screens/WidgetRecommendSettingScreen.kt").readText()
        val options = Regex("""WidgetIllustOption\(type = "([a-z_]+)", label = (strings\.[A-Za-z]+)\)""")
            .findAll(source)
            .map { it.groupValues[1] to it.groupValues[2] }
            .toList()
        assertEquals(
            listOf(
                "recom" to "strings.tabRecommend",
                "day" to "strings.rankingDay",
                "week" to "strings.rankingWeek",
                "month" to "strings.rankingMonth",
                "day_male" to "strings.rankingDayMale",
                "day_female" to "strings.rankingDayFemale",
                "follow_illust" to "strings.tabNew",
            ),
            options,
        )
        assertFalse(source.contains("strings.widgetSourceFollow"), "widgetSourceFollow 应为零引用")
    }

    @Test
    fun `COUI 小组件设置页只保留一个动态选项`() {
        val source = locateSharedSourceFile("ui/coui/page/CouiWidgetRecommendScreen.kt").readText()
        val feedBlock = source.substringAfter("val feedOptions = remember(strings) {")
            .substringBefore("val pictureSourceOptions")
        val options = Regex("\"([a-z_]+)\" to (strings\\.[A-Za-z]+)")
            .findAll(feedBlock)
            .map { it.groupValues[1] to it.groupValues[2] }
            .toList()
        assertEquals(
            listOf(
                "recom" to "strings.tabRecommend",
                "day" to "strings.rankingDay",
                "week" to "strings.rankingWeek",
                "month" to "strings.rankingMonth",
                "day_male" to "strings.rankingDayMale",
                "day_female" to "strings.rankingDayFemale",
                "follow_illust" to "strings.tabNew",
            ),
            options,
        )
        assertFalse(source.contains("strings.widgetSourceFollow"), "widgetSourceFollow 应为零引用")
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("未找到共享源码文件: $relativePath")
    }
}
