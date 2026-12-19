package com.perol.pixez.shared.ui.coui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.LayoutDirection
import com.perol.pixez.shared.ui.coui.core.computeCouiOfficialNavigationBarAccessoryLayout
import com.perol.pixez.shared.ui.coui.core.shouldUseOfficialCouiNavigationBar
import com.perol.pixez.shared.ui.coui.icon.CouiIcons
import com.perol.pixez.shared.ui.navigation.MAIN_TAB_DESCRIPTORS
import com.perol.pixez.shared.ui.navigation.RootComponent
import com.perol.pixez.shared.ui.navigation.resolveMainTabIndex
import com.perol.pixez.shared.ui.navigation.resolveVisibleMainTabDescriptors
import com.perol.pixez.shared.ui.skin.couiNavIconsForTab
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CouiBottomBarOfficialStyleTest {

    @Test
    fun `resolveVisibleMainTabDescriptors keeps 5 tabs for HyperOS and 4 tabs without Search for COUI`() {
        val hyperOsTabs = resolveVisibleMainTabDescriptors(isCouiSkin = false)
        assertEquals(MAIN_TAB_DESCRIPTORS.size, hyperOsTabs.size)
        assertEquals(RootComponent.MAIN_TAB_ORDER, hyperOsTabs.map { it.tab })

        val couiTabs = resolveVisibleMainTabDescriptors(isCouiSkin = true)
        assertEquals(
            listOf(
                RootComponent.MainTab.Hello,
                RootComponent.MainTab.Ranking,
                RootComponent.MainTab.New,
                RootComponent.MainTab.Spotlight,
            ),
            couiTabs.map { it.tab },
        )
        assertFalse(couiTabs.any { it.tab == RootComponent.MainTab.Search })
    }

    @Test
    fun `resolveMainTabIndex maps visible tabs and clamps missing Search to 0`() {
        val couiTabs = resolveVisibleMainTabDescriptors(isCouiSkin = true)
        assertEquals(0, resolveMainTabIndex(couiTabs, RootComponent.MainTab.Hello))
        assertEquals(1, resolveMainTabIndex(couiTabs, RootComponent.MainTab.Ranking))
        assertEquals(2, resolveMainTabIndex(couiTabs, RootComponent.MainTab.New))
        assertEquals(3, resolveMainTabIndex(couiTabs, RootComponent.MainTab.Spotlight))
        assertEquals(0, resolveMainTabIndex(couiTabs, RootComponent.MainTab.Search))
    }

    @Test
    fun `couiNavIconsForTab provides distinct selected icons for 4 main tabs and Search icon`() {
        val fallback: ImageVector = CouiIcons.More
        val middleTabs = listOf(
            RootComponent.MainTab.Hello,
            RootComponent.MainTab.Ranking,
            RootComponent.MainTab.New,
            RootComponent.MainTab.Spotlight,
        )
        middleTabs.forEach { tab ->
            val (icon, selectedIcon) = couiNavIconsForTab(tab, fallback)
            assertNotEquals(fallback, icon, "tab=$tab should not use fallback icon")
            assertNotEquals(fallback, selectedIcon, "tab=$tab should not use fallback selectedIcon")
            assertNotEquals(icon, selectedIcon, "tab=$tab should have distinct selectedIcon")
        }

        val (searchIcon, searchSelectedIcon) = couiNavIconsForTab(RootComponent.MainTab.Search, fallback)
        assertEquals(CouiIcons.Search, searchIcon)
        assertEquals(CouiIcons.Search, searchSelectedIcon)
    }

    @Test
    fun `shouldUseOfficialCouiNavigationBar requires API 34+, floating, backdrop, and renderer`() {
        assertTrue(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 34,
                isFloating = true,
                hasBackdrop = true,
                hasRenderer = true,
            ),
        )
        assertTrue(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 35,
                isFloating = true,
                hasBackdrop = true,
                hasRenderer = true,
            ),
        )
        assertFalse(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 33,
                isFloating = true,
                hasBackdrop = true,
                hasRenderer = true,
            ),
        )
        assertFalse(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 34,
                isFloating = false,
                hasBackdrop = true,
                hasRenderer = true,
            ),
        )
        assertFalse(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 34,
                isFloating = true,
                hasBackdrop = false,
                hasRenderer = true,
            ),
        )
        assertFalse(
            shouldUseOfficialCouiNavigationBar(
                sdkInt = 34,
                isFloating = true,
                hasBackdrop = true,
                hasRenderer = false,
            ),
        )
    }

    @Test
    fun `CouiBottomBar uses official NavigationBar without hand-written floating surface`() {
        val source = locateSharedSourceFile("ui/coui/core/CouiBottomBar.kt").readText()
        assertTrue(source.contains("NavigationBar("))
        assertTrue(source.contains("CouiNavigationItem("))
        assertTrue(source.contains("rememberPooledCouiNavigationRenderer("))
        assertFalse(source.contains("rememberPooledCouiFloatingRenderer()"))
        assertFalse(source.contains("couiFloatingSurface"))
        assertFalse(source.contains("CouiFloatingRenderer.standalone()"))
        assertFalse(source.contains("androidx.compose.material3"))
        assertFalse(source.contains("top.yukonga.miuix"))
    }

    @Test
    fun `CouiBottomBar does not warm a floating renderer for docked mode`() {
        val source = locateSharedSourceFile("ui/coui/core/CouiBottomBar.kt").readText()
        assertTrue(
            source.contains("isFloating &&") &&
                source.contains("rememberPooledCouiNavigationRenderer()"),
            "贴底栏模式不应创建 COUI 浮动材质的 renderer",
        )
    }

    @Test
    fun `floating navigation bar uses a three surface renderer pool`() {
        val poolSource = locateSharedSourceFile("ui/coui/core/CouiRendererPool.kt").readText()
        val barSource = locateSharedSourceFile("ui/coui/core/CouiBottomBar.kt").readText()

        assertTrue(
            poolSource.contains("BoundedObjectPool(maxSize = 2) { CouiFloatingRenderer() }") &&
                poolSource.contains("rememberPooledCouiNavigationRenderer("),
            "COUI NavigationBar requires a renderer with surfaceCount=3",
        )
        assertTrue(barSource.contains("rememberPooledCouiNavigationRenderer()"))
        assertFalse(barSource.contains("rememberPooledCouiFloatingRenderer()"))
    }

    @Test
    fun `CouiBottomBar forwards visible to NavigationBar`() {
        val source = locateSharedSourceFile("ui/coui/core/CouiBottomBar.kt").readText()
        assertTrue(source.contains("visible: Boolean = true"))
        assertTrue(source.contains("visible = visible"))
    }

    @Test
    fun `computeCouiOfficialNavigationBarAccessoryLayout computes exact 56dp bounds in phone, wide and RTL layouts`() {
        // 标准手机竖屏（400dp 宽，1dp = 2px，4 个主标签），无 tappableBottom（手势导航）
        val phone = computeCouiOfficialNavigationBarAccessoryLayout(
            barWidthPx = 800f,
            barHeightPx = 192f, // (16 + 56 + 16 + 8) * 2
            density = 2f,
            layoutDirection = LayoutDirection.Ltr,
            itemCount = 4,
            tappableBottomPx = 0f,
        )
        assertEquals(Rect(32f, 32f, 144f, 144f), phone.leftBounds)
        assertEquals(Rect(656f, 32f, 768f, 144f), phone.rightBounds)

        // 宽屏居中（800dp 宽，1dp = 2px，4 项行最大宽 464dp = 928px -> 左右居中留白 (1536 - 928) / 2 = 304px）
        val tablet = computeCouiOfficialNavigationBarAccessoryLayout(
            barWidthPx = 1600f,
            barHeightPx = 192f,
            density = 2f,
            layoutDirection = LayoutDirection.Ltr,
            itemCount = 4,
            tappableBottomPx = 0f,
        )
        assertEquals(Rect(336f, 32f, 448f, 144f), tablet.leftBounds)
        assertEquals(Rect(1152f, 32f, 1264f, 144f), tablet.rightBounds)

        // RTL 镜像：左侧设置附件位于物理右侧，右侧搜索附件位于物理左侧
        val rtl = computeCouiOfficialNavigationBarAccessoryLayout(
            barWidthPx = 800f,
            barHeightPx = 240f, // 含 32dp(64px) tappableBottom
            density = 2f,
            layoutDirection = LayoutDirection.Rtl,
            itemCount = 4,
            tappableBottomPx = 64f,
        )
        assertEquals(Rect(656f, 32f, 768f, 144f), rtl.leftBounds)
        assertEquals(Rect(32f, 32f, 144f, 144f), rtl.rightBounds)
    }

    @Test
    fun `COUI bottom bar accessories bind Settings and Search container transition anchors`() {
        val navBarSource = locateSharedSourceFile("ui/skin/UiSkinNavigationBar.kt").readText()
        val couiBottomBarSource = locateSharedSourceFile("ui/coui/core/CouiBottomBar.kt").readText()

        assertTrue(
            navBarSource.contains("transitionConfig = Config.Settings") &&
                navBarSource.contains("transitionConfig = Config.Search(\"\")"),
            "UiSkinNavigationBar 必须为 COUI 底栏设置与搜索附件绑定对应的 Config 容器转场目标",
        )
        assertTrue(
            couiBottomBarSource.contains("containerTransitionBounds(") &&
                couiBottomBarSource.contains("CouiOfficialAccessoryAnchors("),
            "CouiBottomBar 必须在贴底栏与官方浮动底栏同时登记附件转场锚点，防止误从右上角按钮弹出",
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
