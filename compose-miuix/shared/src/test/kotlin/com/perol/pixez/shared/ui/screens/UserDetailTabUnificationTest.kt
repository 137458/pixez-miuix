package com.perol.pixez.shared.ui.screens

import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 双皮肤个人主页 TabRow 位置统一、实现统一与首次切换动画保活的源码接线测试。
 */
class UserDetailTabUnificationTest {

    private fun uiDir(): Path {
        var dir: Path? = Path.of(System.getProperty("user.dir")).toAbsolutePath()
        repeat(8) {
            val current = dir ?: return@repeat
            val candidate = current.resolve("shared/src/main/kotlin/com/perol/pixez/shared/ui")
            if (candidate.isDirectory()) return candidate
            dir = current.parent
        }
        error("未定位到 ui 源码目录（working dir=${System.getProperty("user.dir")}）")
    }

    @Test
    fun `MIUIX 个人主页使用共享可折叠头部且不向两个 Tab 重复传 header`() {
        val screenSource = uiDir().resolve("screens/UserDetailScreen.kt").readText()
        val tabSectionSource = uiDir().resolve("screens/UserDetailTabSection.kt").readText()

        assertTrue(
            "UserDetailHeaderCollapseState" in screenSource,
            "UserDetailScreen 应使用 UserDetailHeaderCollapseState 管理唯一共享资料区与主 TabRow",
        )
        assertTrue(
            "pageState.headerCollapseOffsetPx" in screenSource,
            "UserDetailScreen 应持久化保存 headerCollapseOffsetPx",
        )
        assertFalse(
            "header = headerContent" in screenSource,
            "UserWorksTab / UserBookmarksTab 不应再接收共享的 UserDetailTabHeader，避免切 Tab 时资料区与主 TabRow 重复/跳动",
        )
        assertTrue(
            "MiuixGlassTabRow(" in screenSource && "MiuixGlassTabRowInContent(" in tabSectionSource,
            "UserDetailScreen 主 TabRow 应置于采样源之外使用 MiuixGlassTabRow，UserDetailTabSection 列表内子 Tab 保持使用 MiuixGlassTabRowInContent",
        )
        assertTrue(
            "topBlurOverlay =" in screenSource && "backdropSourceModifier =" in screenSource,
            "UserDetailScreen 应将采样源限定在正文与资料区，并通过 topBlurOverlay 将顶栏渐变模糊延伸至吸顶 Tab 下沿",
        )
        assertTrue(
            ".padding(horizontal = 16.dp, vertical = 6.dp)" in screenSource &&
                ".padding(horizontal = 8.dp, vertical = 2.dp)" in tabSectionSource,
            "MIUIX 主/副 TabRow 应统一保持 16.dp 视觉左右边距",
        )
    }

    @Test
    fun `MIUIX 个人主页瀑布流将三态内聚在 IllustStaggeredGrid 内部避免重建底部 TabRow`() {
        val gridSource = uiDir().resolve("components/IllustStaggeredGrid.kt").readText()
        val tabSectionSource = uiDir().resolve("screens/UserDetailTabSection.kt").readText()

        assertTrue(
            "stateContent: (@Composable () -> Unit)? = null" in gridSource,
            "IllustStaggeredGrid 应支持 stateContent 参数以便在网格内渲染加载/空/错误三态",
        )
        assertTrue(
            "stateContent = stateContent" in tabSectionSource,
            "IllustTabBody 应向 IllustStaggeredGrid 传入 stateContent 保持 header 存活",
        )
        assertFalse(
            "loading_tab_header" in tabSectionSource ||
                "empty_tab_header" in tabSectionSource ||
                "error_tab_header" in tabSectionSource,
            "IllustTabBody 不应再通过 loading_tab_header / empty_tab_header / error_tab_header 切换 LazyColumn 重建 header",
        )
    }

    @Test
    fun `COUI 个人主页将主 TabRow 置于共享资料区下方且在 CouiIllustGrid 内渲染三态`() {
        val couiSource = uiDir().resolve("coui/page/CouiUserDetailScreen.kt").readText()

        assertFalse(
            "topBarBottom =" in couiSource,
            "COUI 个人主页顶栏不再放置 topBarBottom，避免主 TabRow 位于头像资料区上方",
        )
        assertTrue(
            "UserDetailHeaderCollapseState" in couiSource,
            "COUI 个人主页应使用 UserDetailHeaderCollapseState 管理共享资料区与主 TabRow",
        )
        assertTrue(
            "pageState.headerCollapseOffsetPx" in couiSource,
            "COUI 个人主页应持久化保存 headerCollapseOffsetPx",
        )
        assertTrue(
            "stateContent = stateContent" in couiSource,
            "CouiUserTabBody 应向 CouiIllustGrid 传入 stateContent 保持底部公开/私密 TabRow 存活",
        )
        assertFalse(
            "CouiUserTabPlaceholderList" in couiSource,
            "CouiUserDetailScreen 不应再使用 CouiUserTabPlaceholderList 切换容器导致底部 TabRow 首次切换丢动画",
        )
        assertTrue(
            ".padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 6.dp)" in couiSource &&
                "padding(start = 6.dp, top = 4.dp, end = 6.dp, bottom = 2.dp)" in couiSource,
            "COUI 主/副分段控件应统一保持 16.dp 视觉左右边距",
        )
    }
}
