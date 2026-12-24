package com.perol.pixez.shared.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * Xiaomi HyperOS / MIUIX 宽屏悬浮玻璃侧边导航栏 ([GlassNavigationRail])。
 * 标签文案与图标统一读 [MAIN_TAB_DESCRIPTORS]，与底栏 [MainBottomBar] 及 Pager 同源。
 */
@Composable
fun MainNavigationRail(
    activeTab: RootComponent.MainTab,
    onTabSelected: (RootComponent.MainTab) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    isAmoled: Boolean = false,
    state: GlassNavigationRailState = rememberGlassNavigationRailState(initialExpanded = true),
    onSettingsClick: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val hapticFeedback = LocalHapticFeedback.current
    val isDark = LocalAppExtraColors.current.isDark
    val descriptors = MAIN_TAB_DESCRIPTORS
    val settingsIcon = remember { MiuixIcons.Symbol.Settings.toImageVector() }

    val primaryItems = remember(strings) {
        descriptors.map { descriptor ->
            GlassNavigationItem(
                icon = descriptor.icon,
                label = descriptor.label(strings),
            )
        }
    }
    val secondaryItems = remember(strings, onSettingsClick) {
        if (onSettingsClick != null) {
            listOf(
                GlassNavigationItem(
                    icon = settingsIcon,
                    label = strings.tabSettings,
                ),
            )
        } else {
            emptyList()
        }
    }
    val railMaterial = remember(isDark, isAmoled) {
        if (isDark && isAmoled) {
            GlassMaterials.puredThinGlass(true).copy(
                first = GlassColorLayer(
                    color = Color.Black.copy(alpha = 0.62f),
                    mode = GlassColorBlendMode.SrcOver,
                ),
            )
        } else {
            GlassMaterials.puredThinGlass(isDark)
        }
    }
    val railStroke = remember(isDark, isAmoled) {
        if (isDark && isAmoled) {
            GlassEdgeStrokes.MiddleDark.copy(color = Color.White.copy(alpha = 0.22f))
        } else {
            GlassEdgeStrokes.forTheme(
                isDark = isDark,
                light = GlassEdgeStrokes.MiddleLight,
                dark = GlassEdgeStrokes.MiddleDark,
            )
        }
    }

    GlassNavigationRail(
        items = primaryItems,
        secondaryItems = secondaryItems,
        selectedIndex = resolveMainTabIndex(descriptors, activeTab),
        onSelect = { index ->
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            val target = descriptors.getOrNull(index)
            if (target != null) {
                onTabSelected(target.tab)
            } else if (index == descriptors.size && onSettingsClick != null) {
                onSettingsClick()
            }
        },
        backdrop = backdrop,
        state = state,
        style = GlassDefaults.style(isDark),
        material = railMaterial,
        stroke = railStroke,
        shadow = GlassShadows.Float,
        expandContentDescription = strings.expand,
        collapseContentDescription = strings.collapse,
        modifier = modifier.fillMaxSize(),
    )
}

/** 宽屏玻璃侧栏展开时的推荐内容起始预留宽度。 */
internal val MainNavigationRailExpandedReserveWidth =
    GlassNavigationRailDefaults.ExpandedWidth + GlassNavigationRailDefaults.Margin * 2
