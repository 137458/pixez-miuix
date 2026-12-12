package com.perol.pixez.shared.ui.components

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * MIUIX 玻璃弹窗统一与 COUI 登录/过期弹窗对称守护测试。
 */
class GlassDialogMigrationTest {

    @Test
    fun `resolveDualDialogButtonSpecs places secondary left and primary right by default`() {
        var secondaryClicks = 0
        var primaryClicks = 0
        val (left, right) = resolveDualDialogButtonSpecs(
            secondaryText = "暂不登录",
            onSecondaryClick = { secondaryClicks += 1 },
            primaryText = "去登录",
            onPrimaryClick = { primaryClicks += 1 },
        )

        assertEquals("暂不登录", left.text)
        assertEquals(GlassDialogButtonRole.Normal, left.role)
        assertTrue(left.enabled)

        assertEquals("去登录", right.text)
        assertEquals(GlassDialogButtonRole.Primary, right.role)
        assertTrue(right.enabled)

        left.onClick()
        right.onClick()
        assertEquals(1, secondaryClicks)
        assertEquals(1, primaryClicks)
    }

    @Test
    fun `resolveDualDialogButtonSpecs swaps order when primaryFirst is true and preserves destructive role and enabled flags`() {
        var secondaryClicks = 0
        var primaryClicks = 0
        val (left, right) = resolveDualDialogButtonSpecs(
            secondaryText = "Cancel",
            onSecondaryClick = { secondaryClicks += 1 },
            primaryText = "Delete",
            onPrimaryClick = { primaryClicks += 1 },
            secondaryEnabled = false,
            primaryEnabled = true,
            primaryRole = GlassDialogButtonRole.Destructive,
            primaryFirst = true,
        )

        assertEquals("Delete", left.text)
        assertEquals(GlassDialogButtonRole.Destructive, left.role)
        assertTrue(left.enabled)

        assertEquals("Cancel", right.text)
        assertEquals(GlassDialogButtonRole.Normal, right.role)
        assertFalse(right.enabled)

        left.onClick()
        right.onClick()
        assertEquals(1, primaryClicks)
        assertEquals(1, secondaryClicks)
    }

    @Test
    fun `all MIUIX simple and dual-button dialogs use GlassDialog and standard GlassDialog buttons`() {
        val dualButtonDialogFiles = listOf(
            "ui/components/AuthExpiredDialog.kt",
            "ui/components/ClipboardOAuthDialog.kt",
            "ui/components/ConfirmDialog.kt",
            "ui/components/AddTagDialog.kt",
            "ui/screens/BookTagSelectDialog.kt",
            "ui/screens/HelloScreen.kt",
            "ui/screens/NewScreen.kt",
            "ui/screens/AccountEditScreen.kt",
            "ui/screens/DataExportScreen.kt",
            "ui/screens/DownloadSettingScreen.kt",
            "ui/screens/RankingScreen.kt",
            "ui/screens/ThemeSettingScreen.kt",
        )
        dualButtonDialogFiles.forEach { path ->
            val src = locateSharedSourceFile(path).readText()
            assertTrue(src.contains("GlassDialog("), "$path 必须迁移至 GlassDialog")
            assertTrue(src.contains("GlassDialogDualButtons("), "$path 必须使用标准横排 GlassDialogDualButtons")
            assertFalse(src.contains("OverlayDialog("), "$path 不得残留 OverlayDialog")
            assertFalse(src.contains("WindowDialog("), "$path 不得残留 WindowDialog")
        }

        val aboutSrc = locateSharedSourceFile("ui/screens/AboutScreen.kt").readText()
        assertTrue(aboutSrc.contains("GlassDialog("), "AboutScreen 免责声明弹窗必须迁移至 GlassDialog")
        assertTrue(aboutSrc.contains("GlassDialogActionButton("), "AboutScreen 单按钮弹窗必须使用 GlassDialogActionButton")
        assertFalse(aboutSrc.contains("OverlayDialog("), "AboutScreen 不得残留 OverlayDialog")
    }

    @Test
    fun `MIUIX login prompts sit inside LocalBackdrop and Scaffold scope`() {
        val helloSrc = locateSharedSourceFile("ui/screens/HelloScreen.kt").readText()
        val helloScaffoldIdx = helloSrc.indexOf("BlurTopBarScaffold(")
        val helloDialogIdx = helloSrc.indexOf("GlassDialog(")
        assertTrue(helloScaffoldIdx >= 0 && helloDialogIdx > helloScaffoldIdx, "HelloScreen 登录弹窗必须位于 BlurTopBarScaffold 内以采集 LocalBackdrop")

        val newSrc = locateSharedSourceFile("ui/screens/NewScreen.kt").readText()
        val newBackdropIdx = newSrc.indexOf("LocalBackdrop provides backdrop")
        val newDialogIdx = newSrc.indexOf("GlassDialog(")
        assertTrue(newBackdropIdx >= 0 && newDialogIdx > newBackdropIdx, "NewScreen 登录弹窗必须位于 LocalBackdrop 作用域内")

        val rankingSrc = locateSharedSourceFile("ui/screens/RankingScreen.kt").readText()
        val rankingBackdropIdx = rankingSrc.indexOf("LocalBackdrop provides backdrop")
        val rankingDialogIdx = rankingSrc.indexOf("GlassDialog(")
        assertTrue(rankingBackdropIdx >= 0 && rankingDialogIdx > rankingBackdropIdx, "RankingScreen 日期弹窗必须位于 LocalBackdrop 作用域内")
    }

    @Test
    fun `RootContent hosts root Scaffold and rootBackdrop above AuthExpiredDialog and ClipboardOAuthDialog`() {
        val rootSrc = locateSharedSourceFile("ui/navigation/RootContent.kt").readText()
        val scaffoldIdx = rootSrc.indexOf("Scaffold(")
        val rootBackdropIdx = rootSrc.indexOf("LocalBackdrop provides rootBackdrop")
        val clipboardIdx = rootSrc.indexOf("ClipboardOAuthDialog(")
        val authExpiredIdx = rootSrc.indexOf("AuthExpiredDialog(")

        assertTrue(scaffoldIdx >= 0, "RootContent 必须提供根 Scaffold 以承载 GlassDialog 弹层")
        assertTrue(rootBackdropIdx in (scaffoldIdx + 1) until clipboardIdx, "rootBackdrop 必须包裹根级弹层")
        assertTrue(rootBackdropIdx in (scaffoldIdx + 1) until authExpiredIdx, "rootBackdrop 必须包裹过期弹窗")
        assertTrue(rootSrc.contains(".blurBackdropSource(rootBackdrop)"), "RootContent 内容容器必须向 rootBackdrop 注册采样源")
    }

    @Test
    fun `COUI login prompt covers HelloScreen and COUI root dialogs preserve visible transition`() {
        val couiHelloSrc = locateSharedSourceFile("ui/coui/page/CouiHelloScreen.kt").readText()
        assertTrue(
            couiHelloSrc.contains("CouiLoginPromptDialog(") &&
                couiHelloSrc.contains("feed.showLoginDialog") &&
                couiHelloSrc.contains("feed.dismissLoginDialog") &&
                couiHelloSrc.contains("feed.goLogin"),
            "CouiHelloScreen 必须复用 CouiLoginPromptDialog 响应未登录提示状态",
        )

        val couiNewSrc = locateSharedSourceFile("ui/coui/page/CouiNewScreen.kt").readText()
        assertTrue(couiNewSrc.contains("CouiLoginPromptDialog("), "CouiNewScreen 必须调用共享的 CouiLoginPromptDialog")
        assertFalse(
            couiNewSrc.contains("private fun CouiLoginPromptDialog("),
            "CouiLoginPromptDialog 应抽取到公共 COUI 组件文件，避免两页重复实现",
        )

        val couiOverlaysSrc = locateSharedSourceFile("ui/coui/component/CouiRootOverlays.kt").readText()
        assertTrue(couiOverlaysSrc.contains("internal fun CouiLoginPromptDialog("), "CouiRootOverlays 必须提供共享的 CouiLoginPromptDialog")
        assertFalse(
            couiOverlaysSrc.contains("if (!show) return"),
            "COUI 根级弹窗必须保持组合并通过 Dialog(visible = show) 驱动进退场动画",
        )
        assertFalse(couiOverlaysSrc.contains("top.yukonga.miuix"), "ui/coui 目录禁止引入 MIUIX")
        assertFalse(couiOverlaysSrc.contains("androidx.compose.material3"), "ui/coui 目录禁止引入 Material 3")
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
