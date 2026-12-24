package com.perol.pixez.shared.ui.screens

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 收藏弹窗的标签合并契约与两皮肤接线契约。
 *
 * 合并规则：选中的收藏标签（按 bookTagList 原顺序）在前，autoTagWhenStar 为真时作品标签在后，
 * 同名只保留第一次出现，整体截断到前 10 个，以单个空格拼接，空串返回 null。
 */
class BookTagSelectDialogTest {

    @Test
    fun `常规数据_选中收藏标签在前且作品标签在后`() {
        assertEquals(
            "landscape portrait 原创 插画",
            mergeBookmarkTags(
                selectedBookTags = listOf("landscape", "portrait"),
                illustTags = listOf("原创", "插画"),
                autoTagWhenStar = true,
            ),
        )
        // 只选一个收藏标签时顺序仍然稳定。
        assertEquals(
            "landscape 原创 插画",
            mergeBookmarkTags(
                selectedBookTags = listOf("landscape"),
                illustTags = listOf("原创", "插画"),
                autoTagWhenStar = true,
            ),
        )
    }

    @Test
    fun `autoTagWhenStar 关闭时只提交选中的收藏标签`() {
        assertEquals(
            "landscape portrait",
            mergeBookmarkTags(
                selectedBookTags = listOf("landscape", "portrait"),
                illustTags = listOf("原创", "插画"),
                autoTagWhenStar = false,
            ),
        )
    }

    @Test
    fun `全不选且关闭自动标签时 tags 为 null`() {
        assertNull(
            mergeBookmarkTags(
                selectedBookTags = emptyList(),
                illustTags = listOf("原创", "插画"),
                autoTagWhenStar = false,
            ),
        )
    }

    @Test
    fun `全不选但开启自动标签时退化为作品标签`() {
        assertEquals(
            "原创 插画",
            mergeBookmarkTags(
                selectedBookTags = emptyList(),
                illustTags = listOf("原创", "插画"),
                autoTagWhenStar = true,
            ),
        )
        // 作品标签为空且无选中项时同样为 null。
        assertNull(mergeBookmarkTags(emptyList(), emptyList(), autoTagWhenStar = true))
    }

    @Test
    fun `同名标签只保留一次且保留收藏标签位置`() {
        assertEquals(
            "landscape portrait 原创",
            mergeBookmarkTags(
                selectedBookTags = listOf("landscape", "portrait"),
                illustTags = listOf("landscape", "原创", "portrait"),
                autoTagWhenStar = true,
            ),
        )
        // 选中列表内部重名也只留一次。
        assertEquals(
            "landscape 原创",
            mergeBookmarkTags(
                selectedBookTags = listOf("landscape", "landscape"),
                illustTags = listOf("原创"),
                autoTagWhenStar = true,
            ),
        )
    }

    @Test
    fun `全选且总数超过十个时截断到前十个`() {
        val bookTags = (1..12).map { "book$it" }
        val illustTags = (1..12).map { "illust$it" }

        // 全选：收藏标签 12 个在前，作品标签全部被 10 个上限截掉。
        assertEquals(
            (1..10).joinToString(" ") { "book$it" },
            mergeBookmarkTags(bookTags, illustTags, autoTagWhenStar = true),
        )
        // 只选 3 个收藏标签：前 3 个是收藏标签，后 7 个来自作品标签。
        assertEquals(
            "book1 book2 book3 " + (1..7).joinToString(" ") { "illust$it" },
            mergeBookmarkTags(bookTags.take(3), illustTags, autoTagWhenStar = true),
        )
        // 关闭自动标签时截断只作用于收藏标签。
        assertEquals(
            (1..10).joinToString(" ") { "book$it" },
            mergeBookmarkTags(bookTags, illustTags, autoTagWhenStar = false),
        )
    }

    @Test
    fun `刚好十个标签不截断`() {
        val tags = (1..10).map { "t$it" }
        assertEquals(tags.joinToString(" "), mergeBookmarkTags(tags, emptyList(), autoTagWhenStar = true))
        assertEquals(10, mergeBookmarkTags(tags, emptyList(), autoTagWhenStar = true)!!.split(" ").size)
    }

    @Test
    fun `收藏标签列表为空时沿用既有自动标签语义`() {
        // 不弹窗路径：作品标签取前 10 个直接拼接，不做去重。
        val illustTags = (1..12).map { "illust$it" }
        assertEquals(
            (1..10).joinToString(" ") { "illust$it" },
            legacyAutoBookmarkTags(illustTags, autoTagWhenStar = true),
        )
        assertNull(legacyAutoBookmarkTags(illustTags, autoTagWhenStar = false))
        assertNull(legacyAutoBookmarkTags(emptyList(), autoTagWhenStar = true))
    }

    @Test
    fun `收藏动作在标签列表非空时先弹窗且弹窗期间不重复触发`() {
        val actions = locateSharedSourceFile("ui/screens/IllustDetailActions.kt").readText()

        assertTrue(
            actions.contains("bookTagSelectDialog"),
            "rememberIllustDetailActions 必须提供收藏标签多选弹窗插槽",
        )
        assertTrue(
            actions.contains("!showBookTagDialog") && actions.contains("showBookTagDialog && currentPending != null"),
            "弹窗展示期间必须忽略新的收藏点击并阻止退场阶段重复确认，退场延迟清理期间允许重新打开",
        )
        assertTrue(
            actions.contains("if (!isBookmarked && bookTags.isNotEmpty())"),
            "仅在未收藏且收藏标签列表非空时弹窗；已收藏走取消收藏，列表为空保持一点即收藏",
        )
        assertTrue(
            actions.contains("pendingBookTags = bookTags"),
            "弹窗候选必须是点击瞬间的 bookTagList",
        )
        assertTrue(
            actions.contains("currentPending.filter { it in selected }"),
            "确认提交必须按 bookTagList 原顺序输出选中项",
        )
        assertTrue(
            actions.contains("submitBookmark(it, ordered, false, false)"),
            "确认后提交收藏且强制走新增分支，不受弹窗期间状态变化影响",
        )
        assertTrue(
            actions.contains("val target = pendingIllust"),
            "确认时必须提交弹窗打开瞬间的作品，避免弹窗期间切换作品导致收藏错位",
        )
        assertTrue(
            actions.contains("pendingBookTags = null"),
            "取消与确认都必须关闭弹窗",
        )
        assertTrue(
            actions.contains("pendingIllust = null"),
            "取消与确认都必须清空弹窗期间锁定的作品",
        )
        // 取消收藏不得弹窗。
        assertTrue(
            actions.contains("submitBookmark(targetIllust, emptyList(), bookTags.isEmpty(), null)"),
            "已收藏或收藏标签列表为空时直接提交，不弹窗",
        )
    }

    @Test
    fun `MIUIX 弹窗只用 miuix 控件且不新增 i18n key`() {
        val dialog = locateSharedSourceFile("ui/screens/BookTagSelectDialog.kt").readText()

        assertTrue(dialog.contains("MiuixBookTagSelectDialog"), "MIUIX 弹窗组件必须存在")
        assertTrue(dialog.contains("import top.yukonga.miuix.kmp.preference.CheckboxPreference"), "多选行必须用 MIUIX CheckboxPreference")
        assertTrue(dialog.contains("CheckboxPreference("), "每个收藏标签应由整行复选控件呈现")
        assertTrue(dialog.contains("checked = tag in selected"), "复选状态必须跟随当前选中的标签")
        assertTrue(dialog.contains("onConfirm(tags.filter { it in selected })"), "确认时必须按原列表顺序提交选中项")
        assertTrue(dialog.contains("GlassDialog("), "MIUIX 弹窗必须走 GlassDialog")
        assertTrue(dialog.contains("show = show"), "MIUIX GlassDialog 必须用 show 状态播放退场动画")
        assertTrue(dialog.contains("strings.settingBookTags"), "标题必须复用 strings.settingBookTags")
        assertTrue(dialog.contains("strings.cancel"), "取消按钮必须复用 strings.cancel")
        assertTrue(dialog.contains("strings.confirm"), "确认按钮必须复用 strings.confirm")
        assertTrue(dialog.contains("onDismissRequest = onDismiss"), "点击外部与返回键必须中止收藏")
        assertTrue(dialog.contains("LazyColumn("), "标签列表必须可滚动")
        assertFalse(dialog.contains("androidx.compose.material3"), "MIUIX 皮肤禁止引入 Material 3")
    }

    @Test
    fun `COUI 弹窗只用 coui 原语且两皮肤均已接线`() {
        val dialog = locateSharedSourceFile("ui/coui/page/CouiBookTagSelectDialog.kt").readText()
        val couiScreen = locateSharedSourceFile("ui/coui/page/CouiIllustDetailScreen.kt").readText()
        val actions = locateSharedSourceFile("ui/screens/IllustDetailActions.kt").readText()

        assertTrue(dialog.contains("CouiBookTagSelectDialog"), "COUI 弹窗组件必须存在")
        assertTrue(dialog.contains("import com.itos.coui.dialog.Dialog"), "COUI 弹窗必须走官方 Dialog")
        assertTrue(dialog.contains("CouiCheckRow("), "多选行必须用本仓 COUI 复选行（多选语义为 Checkbox，而非开关）")
        assertTrue(dialog.contains("strings.settingBookTags"), "标题必须复用 strings.settingBookTags")
        assertTrue(dialog.contains("strings.cancel"), "取消按钮必须复用 strings.cancel")
        assertTrue(dialog.contains("strings.confirm"), "确认按钮必须复用 strings.confirm")
        assertTrue(dialog.contains("onDismissRequest = onDismiss"), "点击外部与返回键必须中止收藏")
        assertTrue(dialog.contains("LazyColumn("), "标签列表必须可滚动")
        assertFalse(dialog.contains("top.yukonga.miuix"), "ui/coui 目录禁止残留 MIUIX 引用")
        assertFalse(dialog.contains("androidx.compose.material3"), "COUI 皮肤禁止引入 Material 3")

        assertTrue(
            couiScreen.contains("bookTagSelectDialog = {"),
            "COUI 详情页必须把 COUI 弹窗接到收藏动作插槽",
        )
        assertTrue(
            couiScreen.contains("CouiBookTagSelectDialog("),
            "COUI 详情页必须渲染 COUI 弹窗组件",
        )
        assertTrue(
            actions.contains("MiuixBookTagSelectDialog(") && actions.contains("show = showBookTagDialog"),
            "MIUIX 顶栏区块复用默认插槽，必须默认渲染并控制 MIUIX 弹窗退场动画",
        )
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
