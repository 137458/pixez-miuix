package com.perol.pixez.shared.ui.coui.component

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CouiAssistChipAccessibilityTest {

    @Test
    fun `action capsules preserve parent scrolling and search sheets use responsive placement`() {
        val chipSource = locateSharedSourceFile("ui/coui/component/CouiChip.kt").readText()
        val copyTextSource = locateSharedSourceFile("ui/coui/page/CouiCopyTextSettingScreen.kt").readText()
        val downloadSource = locateSharedSourceFile("ui/coui/page/CouiDownloadSettingScreen.kt").readText()
        val searchSource = locateSharedSourceFile("ui/coui/page/CouiSearchScreen.kt").readText()
        val dialogsSource = locateSharedSourceFile("ui/coui/page/CouiSearchDialogs.kt").readText()

        assertTrue(
            chipSource.contains("import com.itos.coui.chip.CouiChipDefaults") &&
                chipSource.contains("internal fun CouiActionChip(") &&
                chipSource.substringAfter("internal fun CouiActionChip(")
                    .substringBefore("internal fun CouiAssistChip(")
                    .let { actionChip ->
                        !actionChip.contains("Chip(") &&
                            actionChip.contains("clickable(") &&
                            actionChip.contains("role = Role.Button") &&
                            actionChip.contains("CouiChipDefaults.colors()") &&
                            actionChip.contains("widthIn(min = 52.dp, max = 300.dp)") &&
                            actionChip.contains("heightIn(min = 48.dp)")
                    },
            "滚动容器内的动作胶囊须保留父滚动、按钮语义、官方色彩与 48dp 触控高度",
        )
        assertTrue(
            copyTextSource.contains("CouiActionChip(") &&
                downloadSource.contains("CouiActionChip(") &&
                searchSource.contains("CouiActionChip("),
            "模板占位符和 SauceNAO 入口都是动作，应使用官方按钮型胶囊",
        )
        val detailSource = locateSharedSourceFile("ui/coui/page/CouiIllustDetailScreen.kt").readText()
        val shieldSource = locateSharedSourceFile("ui/coui/page/CouiShieldScreen.kt").readText()
        assertTrue(
            detailSource.contains("CouiActionChip(") && !detailSource.contains("CouiAssistChip("),
            "COUI 作品详情标签为纯动作入口，应使用 CouiActionChip 而非复选框语义的 CouiAssistChip",
        )
        assertTrue(
            shieldSource.contains("CouiActionChip(") && !shieldSource.contains("CouiAssistChip("),
            "COUI 屏蔽项胶囊为纯动作入口，应使用 CouiActionChip 而非复选框语义的 CouiAssistChip",
        )
        assertTrue(
            Regex("BottomSheet\\([\\s\\S]*?placement = couiDialogPlacement\\(\\)").findAll(dialogsSource).count() == 2,
            "搜索筛选和 SauceNAO 抽屉都应按窗口宽度选择官方 BottomSheet 落位",
        )
    }

    @Test
    fun `assist chip exposes selected state and a 48dp minimum touch target`() {
        val source = locateSharedSourceFile("ui/coui/component/CouiChip.kt").readText()

        assertTrue(
            source.contains("toggleableState = if (selected)") &&
                source.contains("semantics(mergeDescendants = true)") &&
                source.contains("role = Role.Checkbox"),
            "筛选胶囊应向无障碍服务公开可切换的选中状态",
        )
        assertTrue(
            source.contains("widthIn(min = 48.dp)") &&
                source.contains("heightIn(min = 48.dp)"),
            "筛选胶囊触摸目标宽高均至少为 48dp",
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
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
