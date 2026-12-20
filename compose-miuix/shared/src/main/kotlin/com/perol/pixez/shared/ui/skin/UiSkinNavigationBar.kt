package com.perol.pixez.shared.ui.skin

import androidx.compose.runtime.Composable
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.perol.pixez.shared.ui.coui.component.CouiNavigationRail
import com.perol.pixez.shared.ui.coui.core.CouiBarAccessory
import com.perol.pixez.shared.ui.coui.core.CouiBarItem
import com.perol.pixez.shared.ui.coui.core.CouiBottomBar
import com.perol.pixez.shared.ui.coui.icon.CouiIcons
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.RootComponent

/**
 * 按一级标签映射到 COUI 专属的 `(未选中图标, 选中实心图标)` 对。
 */
internal fun couiNavIconsForTab(
    tab: RootComponent.MainTab?,
    fallback: ImageVector,
): Pair<ImageVector, ImageVector> = when (tab) {
    RootComponent.MainTab.Hello -> CouiIcons.Grid to CouiIcons.GridFill
    RootComponent.MainTab.Search -> CouiIcons.Search to CouiIcons.Search
    RootComponent.MainTab.Ranking -> CouiIcons.Rank to CouiIcons.RankFill
    RootComponent.MainTab.New -> CouiIcons.Recent to CouiIcons.RecentFill
    RootComponent.MainTab.Spotlight -> CouiIcons.Compass to CouiIcons.CompassFill
    null -> fallback to fallback
}

private fun List<SkinNavItem>.toCouiBarItems(): List<CouiBarItem> =
    map { item ->
        val (icon, selectedIcon) = couiNavIconsForTab(item.tab, item.icon)
        CouiBarItem(
            title = item.title,
            icon = icon,
            selectedIcon = selectedIcon,
        )
    }

@Composable
internal fun CouiSkinNavigationBar(
    items: List<SkinNavItem>,
    selectedIndex: Int,
    isFloating: Boolean,
    onSelect: (Int) -> Unit,
    pagerState: PagerState,
    onLeftAccessoryClick: (() -> Unit)?,
    onRightAccessoryClick: (() -> Unit)?,
    modifier: Modifier,
    visible: Boolean = true,
) {
    val strings = LocalStrings.current
    val leftAccessory = onLeftAccessoryClick?.let { onClick ->
        CouiBarAccessory(
            icon = CouiIcons.Settings,
            description = strings.tabSettings,
            onClick = onClick,
            transitionConfig = Config.Settings,
        )
    }
    val rightAccessory = onRightAccessoryClick?.let { onClick ->
        CouiBarAccessory(
            icon = CouiIcons.Search,
            description = strings.tabSearch,
            onClick = onClick,
            transitionConfig = Config.Search(""),
        )
    }
    CouiBottomBar(
        items = items.toCouiBarItems(),
        selectedIndex = selectedIndex,
        isFloating = isFloating,
        onSelect = onSelect,
        pagerState = pagerState,
        leftAccessory = leftAccessory,
        rightAccessory = rightAccessory,
        modifier = modifier,
        visible = visible,
    )
}

@Composable
internal fun CouiSkinNavigationRail(
    items: List<SkinNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onSearchClick: (() -> Unit)?,
    modifier: Modifier,
) {
    CouiNavigationRail(
        items = items.toCouiBarItems(),
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        onSearchClick = onSearchClick,
        modifier = modifier,
    )
}
