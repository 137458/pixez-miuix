package com.perol.pixez.shared.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.IosLiquidGlassNavigationBar
import com.perol.pixez.shared.ui.components.backdropBlur
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.transitionBottomBarOccluder
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalBottomBarVisibility = compositionLocalOf { mutableStateOf(true) }

/**
 * 主页 Pager 手势翻页期间的连续标签位置（currentPage + currentPageOffsetFraction）；
 * 非手势滚动时为 null。iOS 液态玻璃底栏滑块在 draw 阶段读取以实现跟手反馈。
 */
val LocalTabGesturePosition = compositionLocalOf { mutableStateOf<Float?>(null) }

/** MIUIX 悬浮底栏风格偏好。 */
enum class MiuixBottomBarStyle(val storageValue: Int) {
    Glass(0),
    IosLiquidGlass(1),
    ;

    companion object {
        fun fromStorageValue(value: Int): MiuixBottomBarStyle =
            entries.firstOrNull { it.storageValue == value } ?: Glass
    }
}

/** 生效后的 MIUIX 底栏渲染形态。 */
internal enum class MiuixBottomBarMode {
    Fixed,
    Glass,
    IosLiquidGlass,
}

internal fun resolveMiuixBottomBarMode(
    isFloating: Boolean,
    style: MiuixBottomBarStyle,
): MiuixBottomBarMode = when {
    !isFloating -> MiuixBottomBarMode.Fixed
    style == MiuixBottomBarStyle.IosLiquidGlass -> MiuixBottomBarMode.IosLiquidGlass
    else -> MiuixBottomBarMode.Glass
}

/**
 * 计算主列表底部预留边距：
 * - 侧栏展示或底栏隐藏时回落 16.dp；
 * - MIUIX 已完成首次真实高度测量时取测量高度 + 8.dp 呼吸间距；
 * - COUI 或首帧尚未测量时使用安全兜底值。
 */
internal fun resolveBottomBarContentPadding(
    isCouiSkin: Boolean,
    showNavigationRail: Boolean,
    barVisible: Boolean,
    isFloating: Boolean,
    measuredHeightDp: Dp,
): Dp = when {
    showNavigationRail || !barVisible -> 16.dp
    !isCouiSkin && measuredHeightDp > 0.dp -> measuredHeightDp + 8.dp
    isFloating -> 100.dp
    else -> 68.dp
}

/**
 * 按浅色、深色与 AMOLED 纯黑场景调优 `GlassNavigationBar` 材质层与高光边缘。
 */
private fun resolveGlassBarMaterial(
    isDark: Boolean,
    isAmoled: Boolean,
): GlassMaterial = when {
    isDark && isAmoled -> GlassMaterials.puredThinGlass(true).copy(
        blurRadius = 24.dp,
        first = GlassColorLayer(
            color = Color.Black.copy(alpha = 0.62f),
            mode = GlassColorBlendMode.SrcOver,
        ),
        second = GlassColorLayer(
            color = Color(0xFF1C1C1E).copy(alpha = 0.32f),
            mode = GlassColorBlendMode.PlusLighter,
        ),
    )

    else -> GlassMaterials.puredThinGlass(isDark)
}

/**
 * MIUIX 底栏宿主：共用 [MAIN_TAB_DESCRIPTORS]，支持三种形态：
 * - [MiuixBottomBarMode.Glass]：HyperOS 官方玻璃悬浮胶囊 + 可选右侧独立设置圆形玻璃按钮；
 * - [MiuixBottomBarMode.IosLiquidGlass]：旧版双层采样色散折射 iOS 液态玻璃胶囊；
 * - [MiuixBottomBarMode.Fixed]：全宽固定毛玻璃底栏，带 [HorizontalDivider] 与显隐过渡动画。
 */
@Composable
fun MainBottomBar(
    activeTab: RootComponent.MainTab,
    onTabSelected: (RootComponent.MainTab) -> Unit,
    modifier: Modifier = Modifier,
    isFloating: Boolean = true,
    style: MiuixBottomBarStyle = MiuixBottomBarStyle.Glass,
    isAmoled: Boolean = false,
    backdrop: Backdrop? = null,
    visible: Boolean = true,
    onSettingsClick: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val hapticFeedback = LocalHapticFeedback.current
    val isDark = LocalAppExtraColors.current.isDark
    val descriptors = MAIN_TAB_DESCRIPTORS
    val selectedIndex = resolveMainTabIndex(descriptors, activeTab)
    val barModifier = if (visible) modifier.transitionBottomBarOccluder() else modifier
    val effectiveMode = resolveMiuixBottomBarMode(isFloating = isFloating, style = style)

    when (effectiveMode) {
        MiuixBottomBarMode.Glass -> {
            val navItems = remember(strings) {
                descriptors.map { descriptor ->
                    GlassNavigationItem(label = descriptor.label(strings), icon = descriptor.icon)
                }
            }
            val glassMaterial = remember(isDark, isAmoled) {
                resolveGlassBarMaterial(isDark = isDark, isAmoled = isAmoled)
            }
            val glassStroke = remember(isDark, isAmoled) {
                if (isDark && isAmoled) {
                    GlassEdgeStrokes.MiddleDark.copy(
                        color = Color.White.copy(alpha = 0.22f),
                    )
                } else {
                    GlassEdgeStrokes.forTheme(
                        isDark = isDark,
                        light = GlassEdgeStrokes.MiddleLight,
                        dark = GlassEdgeStrokes.MiddleDark,
                    )
                }
            }
            val trailingAction: (@Composable () -> Unit)? = onSettingsClick?.let { openSettings ->
                {
                    GlassIconButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            openSettings()
                        },
                        backdrop = backdrop,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                            contentDescription = strings.tabSettings,
                        )
                    }
                }
            }
            GlassNavigationBar(
                items = navItems,
                selectedIndex = selectedIndex,
                onSelect = { index ->
                    val target = descriptors.getOrNull(index) ?: return@GlassNavigationBar
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTabSelected(target.tab)
                },
                backdrop = backdrop,
                visible = visible,
                style = GlassDefaults.style(isDark),
                material = glassMaterial,
                stroke = glassStroke,
                shadow = GlassShadows.Float,
                indicatorColor = GlassNavigationBarDefaults.indicatorColor(),
                indicatorPressedColor = GlassNavigationBarDefaults.indicatorPressedColor(),
                trailingAction = trailingAction,
                modifier = barModifier
                    .padding(horizontal = 20.dp)
                    .widthIn(
                        min = AppConstants.Layout.FLOATING_BAR_MIN_WIDTH_DP.dp,
                        max = AppConstants.Layout.FLOATING_BAR_MAX_WIDTH_DP.dp,
                    ),
            )
        }

        MiuixBottomBarMode.IosLiquidGlass -> {
            val navItems = remember(strings) {
                descriptors.map { descriptor ->
                    NavigationItem(label = descriptor.label(strings), icon = descriptor.icon)
                }
            }
            IosLiquidGlassNavigationBar(
                items = navItems,
                selectedIndex = selectedIndex,
                onItemClick = { index ->
                    val target = descriptors.getOrNull(index) ?: return@IosLiquidGlassNavigationBar
                    onTabSelected(target.tab)
                },
                backdrop = backdrop,
                visible = visible,
                isAmoled = isAmoled,
                modifier = barModifier,
            )
        }

        MiuixBottomBarMode.Fixed -> {
            val colorScheme = MiuixTheme.colorScheme
            val barSurfaceColor = if (isDark && isAmoled) Color.Black else colorScheme.surface
            AnimatedVisibility(
                visible = visible,
                modifier = barModifier.fillMaxWidth(),
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                    initialOffsetY = { it },
                ) + fadeIn(spring(dampingRatio = 0.9f, stiffness = 420f)),
                exit = slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
                    targetOffsetY = { it },
                ) + fadeOut(spring(dampingRatio = 0.9f, stiffness = 420f)),
            ) {
                Column(
                    modifier = if (backdrop != null) {
                        Modifier
                            .fillMaxWidth()
                            .backdropBlur(
                                backdrop = backdrop,
                                tintColor = barSurfaceColor,
                                tintAlpha = if (isDark && isAmoled) 0.92f else 0.96f,
                                blurRadius = 20.dp,
                            )
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colorScheme.outline.copy(alpha = if (isDark && isAmoled) 0.2f else 0.12f),
                    )
                    NavigationBar(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (backdrop != null) Color.Transparent else barSurfaceColor,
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
        }
    }
}
