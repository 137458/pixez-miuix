package com.perol.pixez.shared.ui.navigation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.backdropBlur
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.transitionBottomBarOccluder
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalBottomBarVisibility = compositionLocalOf { mutableStateOf(true) }

/**
 * 悬浮玻璃底栏与固定底栏共用 [MAIN_TAB_DESCRIPTORS]，与侧栏和 Pager 保持一致。
 */
@Composable
fun MainBottomBar(
    activeTab: RootComponent.MainTab,
    onTabSelected: (RootComponent.MainTab) -> Unit,
    modifier: Modifier = Modifier,
    isFloating: Boolean = true,
    backdrop: Backdrop? = null,
    visible: Boolean = true,
) {
    val strings = LocalStrings.current
    val hapticFeedback = LocalHapticFeedback.current
    val descriptors = MAIN_TAB_DESCRIPTORS
    val barModifier = if (visible) modifier.transitionBottomBarOccluder() else modifier

    if (isFloating) {
        val navItems = remember(strings) {
            descriptors.map { descriptor ->
                GlassNavigationItem(label = descriptor.label(strings), icon = descriptor.icon)
            }
        }
        GlassNavigationBar(
            items = navItems,
            selectedIndex = resolveMainTabIndex(descriptors, activeTab),
            onSelect = { index ->
                val target = descriptors.getOrNull(index) ?: return@GlassNavigationBar
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onTabSelected(target.tab)
            },
            backdrop = backdrop,
            visible = visible,
            modifier = barModifier
                .padding(horizontal = 24.dp)
                .widthIn(
                    min = AppConstants.Layout.FLOATING_BAR_MIN_WIDTH_DP.dp,
                    max = AppConstants.Layout.FLOATING_BAR_MAX_WIDTH_DP.dp,
                ),
        )
    } else if (visible) {
        val colorScheme = MiuixTheme.colorScheme
        // 标准固定底栏：应用 Backdrop Blur 96% 高密度毛玻璃与顶部分割线
        val bottomBarModifier = if (backdrop != null) {
            barModifier
                .fillMaxWidth()
                .backdropBlur(
                    backdrop = backdrop,
                    tintColor = colorScheme.surface,
                    tintAlpha = 0.96f,
                    blurRadius = 20.dp,
                )
                .drawBehind {
                    drawLine(
                        color = colorScheme.outline.copy(alpha = 0.12f),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1f,
                    )
                }
        } else {
            barModifier.fillMaxWidth()
        }

        NavigationBar(
            modifier = bottomBarModifier,
            color = if (backdrop != null) Color.Transparent else colorScheme.surface,
        ) {
            descriptors.forEach { descriptor ->
                NavigationBarItem(
                    selected = activeTab == descriptor.tab,
                    onClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTabSelected(descriptor.tab)
                    },
                    icon = descriptor.icon,
                    label = descriptor.label(strings),
                )
            }
        }
    }
}
