package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 平板模式（SettingsRepository.padMode）排布判定与两皮肤接线守护。
 *
 * 判定口径：0 = V:H 跟随屏幕方向；1 = V:V 强制竖排；2 = H:H 强制横排；越界值兜底为跟随方向。
 */
class DetailPadModeLayoutTest {

    @Test
    fun `padMode 0 follows screen orientation`() {
        assertTrue(
            shouldUseDetailHorizontalLayout(padMode = 0, isLandscape = true),
            "V:H 在横屏（宽 > 高）应使用左图右文双栏",
        )
        assertFalse(
            shouldUseDetailHorizontalLayout(padMode = 0, isLandscape = false),
            "V:H 在竖屏应使用上图下文单列",
        )
    }

    @Test
    fun `padMode 1 forces vertical layout regardless of orientation`() {
        assertFalse(
            shouldUseDetailHorizontalLayout(padMode = 1, isLandscape = true),
            "V:V 在横屏也必须保持竖排单列",
        )
        assertFalse(
            shouldUseDetailHorizontalLayout(padMode = 1, isLandscape = false),
            "V:V 在竖屏保持竖排单列",
        )
    }

    @Test
    fun `padMode 2 forces horizontal layout regardless of orientation`() {
        assertTrue(
            shouldUseDetailHorizontalLayout(padMode = 2, isLandscape = true),
            "H:H 在横屏使用左图右文双栏",
        )
        assertTrue(
            shouldUseDetailHorizontalLayout(padMode = 2, isLandscape = false),
            "H:H 在竖屏也必须强制左图右文双栏",
        )
    }

    @Test
    fun `out of range padMode falls back to orientation following`() {
        listOf(-1, -100, 3, 7, Int.MIN_VALUE, Int.MAX_VALUE).forEach { mode ->
            assertTrue(
                shouldUseDetailHorizontalLayout(padMode = mode, isLandscape = true),
                "padMode=$mode 越界应兜底为跟随方向（横屏双栏），不得出现空白页",
            )
            assertFalse(
                shouldUseDetailHorizontalLayout(padMode = mode, isLandscape = false),
                "padMode=$mode 越界应兜底为跟随方向（竖屏单列），不得出现空白页",
            )
        }
    }

    @Test
    fun `horizontal info column keeps 360dp cap and shrinks on narrow container`() {
        // 大屏：信息列封顶 360dp，图片列拿到剩余宽度。
        assertTrue(resolveDetailHorizontalInfoColumnWidthDp(containerWidthDp = 1280f) <= 360f)
        assertTrue(resolveDetailHorizontalInfoColumnWidthDp(containerWidthDp = 1280f) > 0f)
        // 窄屏强制横排：两栏都允许收缩，信息列不得超出容器可用宽度。
        val narrow = resolveDetailHorizontalInfoColumnWidthDp(containerWidthDp = 360f)
        assertTrue(narrow > 0f, "窄屏强制横排时信息列仍需可用")
        assertTrue(narrow < 360f, "窄屏强制横排时信息列必须收缩，不能占满整宽")
    }

    @Test
    fun `MIUIX detail screen wires padMode into two column layout`() {
        val source = locateSharedSourceFile("ui/screens/IllustDetailScreen.kt").readText()

        assertTrue(
            source.contains("shouldUseDetailHorizontalLayout("),
            "MIUIX 详情页应按 padMode 判定是否横排双栏",
        )
        assertTrue(
            source.contains("settings.padMode"),
            "MIUIX 详情页应读取 SettingsRepository.padMode",
        )
        assertTrue(
            source.contains("wideImageListState"),
            "MIUIX 横排双栏的图片列应有独立滚动状态",
        )
        assertTrue(
            source.contains("wideInfoListState"),
            "MIUIX 横排双栏的信息列应有独立滚动状态",
        )
        assertTrue(
            source.contains("resolveDetailHorizontalInfoColumnWidthDp("),
            "MIUIX 横排双栏应按可用宽度分配两栏宽度",
        )
    }

    @Test
    fun `COUI detail screen wires padMode into two column layout`() {
        val source = locateSharedSourceFile("ui/coui/page/CouiIllustDetailScreen.kt").readText()

        assertTrue(
            source.contains("shouldUseDetailHorizontalLayout("),
            "COUI 详情页应按 padMode 判定是否横排双栏",
        )
        assertTrue(
            source.contains("settings.padMode"),
            "COUI 详情页应读取 SettingsRepository.padMode",
        )
        assertFalse(
            source.contains("val isWideScreen = maxWidth >= AppConstants.Layout.WIDE_SCREEN_MIN_WIDTH_DP.dp"),
            "COUI 详情页不得再仅按宽度断点决定双栏，排布方向改由 padMode 决定",
        )
        assertTrue(
            source.contains("wideImageListState"),
            "COUI 横排双栏的图片列应保留独立滚动状态",
        )
        assertTrue(
            source.contains("wideInfoListState"),
            "COUI 横排双栏的信息列应保留独立滚动状态",
        )
    }

    @Test
    fun `both layout setting screens expose the padMode selector in the display mode group`() {
        val miuixSource = locateSharedSourceFile("ui/screens/LayoutSettingScreen.kt").readText()
        val couiSource = locateSharedSourceFile("ui/coui/page/CouiLayoutSettingScreen.kt").readText()

        listOf("strings.padMode", "\"V:H\"", "\"V:V\"", "\"H:H\"", "settingsRepository.padMode").forEach { token ->
            assertTrue(miuixSource.contains(token), "MIUIX 布局设置页应包含 $token")
            assertTrue(couiSource.contains(token), "COUI 布局设置页应包含 $token")
        }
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
