// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
//
// Adapted from InstallerX-Revived (com.rosan.installer.ui.library.FloatingBottomBar)
// and compose-miuix-ui official example (component.liquid.LiquidGlassNavigationBar)
// with core physics and shader pipeline from Kyant0/AndroidLiquidGlass (Apache 2.0).

package com.perol.pixez.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.animation.DampedDragAnimation
import com.perol.pixez.shared.ui.animation.InteractiveHighlight
import com.perol.pixez.shared.ui.libs.liquid.rememberCombinedBackdrop
import com.perol.pixez.shared.ui.navigation.LocalTabGesturePosition
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.material.sensor.rememberDeviceTilt
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

val LocalFloatingBottomBarContentColor = staticCompositionLocalOf { Color.Unspecified }
val LocalFloatingBottomBarTabScale = staticCompositionLocalOf { { 1f } }

/**
 * 点击 tab 时直驱指示器弹簧动画的入口，由调用方创建并传入 [FloatingBottomBar]；
 * 组合期 FloatingBottomBar 注册内部动画器，item 点击处同步调用即零环回延迟起步。
 * StateFlow 环回路径因目标值已达（差值检查）自动跳过，不会重复驱动。
 */
@Stable
class FloatingBottomBarDirectSelector {
    internal var select: ((Int) -> Unit)? = null
    operator fun invoke(index: Int) {
        select?.invoke(index)
    }
}

@Immutable
class FloatingBottomBarColors(
    val containerColor: Color,
    val indicatorColor: Color,
    val contentColor: Color,
    val activeContentColor: Color,
)

object FloatingBottomBarDefaults {
    @Composable
    fun colors(
        containerColor: Color = MiuixTheme.colorScheme.surfaceContainer,
        indicatorColor: Color = MiuixTheme.colorScheme.primary,
        contentColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        activeContentColor: Color = indicatorColor,
    ): FloatingBottomBarColors = FloatingBottomBarColors(
        containerColor = containerColor,
        indicatorColor = indicatorColor,
        contentColor = contentColor,
        activeContentColor = activeContentColor,
    )
}

enum class FloatingBottomBarMode {
    LiquidGlass,
    Blur,
    None,
}

private val iosIndicatorSpecular: EdgeStroke = EdgeStroke(
    width = 1.dp,
    bevel = 2.0.dp,
    color = Color.White.copy(alpha = 0.12f),
    primary = EdgeLightSource(
        x = 0.5f,
        y = -0.3f,
        z = -0.05f,
        color = Color.White,
        intensity = 1f,
    ),
    secondary = EdgeLightSource(
        x = 0.5f,
        y = 0.8f,
        z = -0.5f,
        color = Color.White,
        intensity = 0.4f,
    ),
    peak = EdgePeak.Axial,
)

// Light reference point in normalized UV coordinate system
private const val LIGHT_REF_X = 0.5f
private const val LIGHT_REF_Y = 0.7f
private const val GRAVITY_DIR_THRESHOLD_SQ = 0.01f // |g_xy| > 0.1, ≈ 6° tilt
private val GRAVITY_ANGLE_STEP_RAD = (3.0 * PI / 180.0).toFloat() // 3° quantization step

/**
 * Quantized in-plane gravity direction angle (radians).
 * Returns a [State] so that reads are deferred to the Draw phase, preventing 50Hz sensor Recompositions.
 */
@Composable
private fun rememberQuantizedGravityAngle(): State<Float> {
    val tiltState = rememberDeviceTilt()
    return remember(tiltState) {
        derivedStateOf {
            val tilt = tiltState.value
            val gx = tilt.gravityX
            val gy = tilt.gravityY
            val gMagSq = gx * gx + gy * gy
            if (gMagSq > GRAVITY_DIR_THRESHOLD_SQ) {
                (atan2(gy, gx) / GRAVITY_ANGLE_STEP_RAD).roundToInt() * GRAVITY_ANGLE_STEP_RAD
            } else {
                (-PI / 2).toFloat()
            }
        }
    }
}

/**
 * Tracks gravity angle for specular edge stroke with an extra UV-clockwise angle offset.
 * Value should be read in draw phase lambda (e.g. `onDrawFront = { drawEdgeStroke(...) }`).
 */
@Composable
private fun rememberGravityRotatedHighlight(
    base: EdgeStroke,
    extraDegrees: Float = 0f,
): State<EdgeStroke> {
    val gravityAngle = rememberQuantizedGravityAngle()
    return remember(gravityAngle, base, extraDegrees) {
        derivedStateOf {
            val rad = gravityAngle.value + (extraDegrees * PI / 180.0).toFloat()
            val opposite = rad + PI.toFloat()
            base.copy(
                primary = base.primary.copy(
                    x = LIGHT_REF_X + cos(rad),
                    y = LIGHT_REF_Y + sin(rad),
                ),
                secondary = base.secondary.copy(
                    x = LIGHT_REF_X + cos(opposite),
                    y = LIGHT_REF_Y + sin(opposite),
                ),
            )
        }
    }
}

/**
 * Production-grade Floating Bottom Bar with physical Liquid Glass refraction,
 * chromatic dispersion halo, dual-backdrop sampling, damped drag physics,
 * gravity specular highlight, and multi-tier fallbacks.
 *
 * 三层渲染分别由 [BottomBarBaseLayer] / [BottomBarActiveTabsLayer] / [BottomBarIndicatorLayer] 承载，
 * 本函数仅负责状态持有与图层编排，所有动画与绘制参数保持原样。
 */
@Composable
fun FloatingBottomBar(
    selectedIndex: () -> Int,
    onSelected: (index: Int) -> Unit,
    backdrop: Backdrop?,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    mode: FloatingBottomBarMode = if (isRuntimeShaderSupported() && backdrop != null) FloatingBottomBarMode.LiquidGlass else FloatingBottomBarMode.Blur,
    colors: FloatingBottomBarColors = FloatingBottomBarDefaults.colors(),
    directSelector: FloatingBottomBarDirectSelector? = null,
    isAmoled: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val isDark = LocalAppExtraColors.current.isDark
    val pillShape = remember { CircleShape }
    // 主页 Pager 手势翻页的连续位置；null = 非手势滚动，滑块走 damped spring 动画值
    val gesturePosition = LocalTabGesturePosition.current
    val isLiquidGlassMode = mode == FloatingBottomBarMode.LiquidGlass && backdrop != null && isRuntimeShaderSupported()
    val isBlurMode = mode == FloatingBottomBarMode.Blur && backdrop != null
    val containerColor = when {
        isLiquidGlassMode && isAmoled -> Color.Black.copy(alpha = 0.56f)
        isLiquidGlassMode -> colors.containerColor.copy(alpha = 0.4f)
        isAmoled -> colors.containerColor.copy(alpha = 0.92f)
        else -> colors.containerColor
    }

    val tabsBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()

    var tabWidthPx by remember { mutableFloatStateOf(0f) }
    var totalWidthPx by remember { mutableFloatStateOf(0f) }

    val offsetAnimation = remember { Animatable(0f) }
    val rubberBandPx = with(density) { 4.dp.toPx() }
    val panelOffsetState = remember(rubberBandPx) {
        derivedStateOf {
            if (totalWidthPx == 0f) {
                0f
            } else {
                val fraction = (offsetAnimation.value / totalWidthPx).fastCoerceIn(-1f, 1f)
                rubberBandPx * fraction.sign * EaseOut.transform(abs(fraction))
            }
        }
    }

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val updatedOnSelected by rememberUpdatedState(onSelected)

    class DampedDragAnimationHolder {
        var instance: DampedDragAnimation? = null
    }

    val holder = remember { DampedDragAnimationHolder() }
    var totalDragPx by remember { mutableFloatStateOf(0f) }
    val touchSlopPx = with(density) { 8.dp.toPx() }
    var currentDragValue by remember { mutableFloatStateOf(selectedIndex().toFloat()) }

    val dampedDragAnimation = remember(animationScope, tabsCount, density, isLtr) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedIndex().toFloat(),
            valueRange = 0f..(tabsCount - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            canDrag = { offset ->
                val anim = holder.instance ?: return@DampedDragAnimation true
                if (tabWidthPx == 0f) return@DampedDragAnimation false

                val currentValue = anim.value
                val indicatorX = currentValue * tabWidthPx
                val padding = with(density) { 4.dp.toPx() }
                val globalTouchX = if (isLtr) {
                    padding + indicatorX + offset.x
                } else {
                    totalWidthPx - padding - tabWidthPx - indicatorX + offset.x
                }
                globalTouchX in 0f..totalWidthPx
            },
            onDragStarted = {
                totalDragPx = 0f
                currentDragValue = value
            },
            onDragStopped = {
                val dropIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                val isTapOnSameTab = (dropIndex == currentSelectedIndex()) && (totalDragPx < touchSlopPx)
                val isSwitched = dropIndex != currentSelectedIndex()

                animateToValue(dropIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
                if (isSwitched || isTapOnSameTab) {
                    updatedOnSelected(dropIndex)
                }
            },
            onDrag = { _, dragAmount ->
                totalDragPx += abs(dragAmount.x)
                if (tabWidthPx > 0f) {
                    currentDragValue = (currentDragValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(currentDragValue)
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            },
        ).also { holder.instance = it }
    }

    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { currentSelectedIndex() }.collectLatest { index ->
            val coercedIndex = index.coerceIn(0, tabsCount - 1)
            if (abs(dampedDragAnimation.value - coercedIndex.toFloat()) > 0.001f) {
                dampedDragAnimation.animateToValue(coercedIndex.toFloat())
            }
        }
    }

    // 手势翻页期间把 pager 连续位置同步进 damped 动画基准：松手落位切回 spring 值时无跳变
    // （snap 会打断进行中的 animateToValue，落位后二者目标一致，行为正确）。
    LaunchedEffect(dampedDragAnimation, gesturePosition) {
        snapshotFlow { gesturePosition.value }.collectLatest { position ->
            if (position != null) {
                dampedDragAnimation.updateValue(position)
            }
        }
    }

    val interactiveHighlight =
        if (isLiquidGlassMode) {
            remember(animationScope, tabWidthPx, isLtr, gesturePosition) {
                InteractiveHighlight(
                    animationScope = animationScope,
                    position = { size, _ ->
                        val progress = gesturePosition.value ?: dampedDragAnimation.value
                        Offset(
                            if (isLtr) (progress + 0.5f) * tabWidthPx + panelOffsetState.value
                            else size.width - (progress + 0.5f) * tabWidthPx + panelOffsetState.value,
                            size.height / 2f,
                        )
                    },
                )
            }
        } else {
            null
        }

    val baseHighlight = rememberGravityRotatedHighlight(iosIndicatorSpecular, extraDegrees = -45f)
    val pillHighlight = rememberGravityRotatedHighlight(iosIndicatorSpecular, extraDegrees = 90f)

    val combinedBackdrop = backdrop?.let { rememberCombinedBackdrop(it, tabsBackdrop) }

    // 注册点击直驱：组合期把内部弹簧动画器交给外部 holder，点击处同步调用
    if (directSelector != null) {
        androidx.compose.runtime.DisposableEffect(directSelector, dampedDragAnimation) {
            directSelector.select = { index ->
                dampedDragAnimation.animateToValue(index.toFloat())
            }
            onDispose {
                directSelector.select = null
            }
        }
    }

    Box(
        modifier = modifier.width(IntrinsicSize.Min),
        contentAlignment = Alignment.CenterStart,
    ) {
        // ── 1. Base Layer（未选中状态底层外壳） ──
        BottomBarBaseLayer(
            colors = colors,
            pillShape = pillShape,
            panelOffsetState = panelOffsetState,
            isDark = isDark,
            isLiquidGlassMode = isLiquidGlassMode,
            isBlurMode = isBlurMode,
            containerColor = containerColor,
            backdrop = backdrop,
            dampedDragAnimation = dampedDragAnimation,
            baseHighlight = baseHighlight,
            interactiveHighlight = interactiveHighlight,
            onSizeChanged = { coords ->
                totalWidthPx = coords.width.toFloat()
                val contentWidthPx = totalWidthPx - with(density) { 8.dp.toPx() }
                tabWidthPx = (contentWidthPx / tabsCount).coerceAtLeast(0f)
            },
            content = content,
        )

        // ── 2. Active Tabs Layer（激活状态隐藏层，供 tabsBackdrop 录制高亮状态） ──
        BottomBarActiveTabsLayer(
            isLiquidGlassMode = isLiquidGlassMode,
            backdrop = backdrop,
            pillShape = pillShape,
            panelOffsetState = panelOffsetState,
            dampedDragAnimation = dampedDragAnimation,
            colors = colors,
            containerColor = containerColor,
            interactiveHighlight = interactiveHighlight,
            tabsBackdrop = tabsBackdrop,
            content = content,
        )

        // ── 3. Indicator Layer（双重背景采样透镜折射滑块） ──
        BottomBarIndicatorLayer(
            tabWidthPx = tabWidthPx,
            totalWidthPx = totalWidthPx,
            density = density,
            isLiquidGlassMode = isLiquidGlassMode,
            combinedBackdrop = combinedBackdrop,
            dampedDragAnimation = dampedDragAnimation,
            gesturePosition = gesturePosition,
            panelOffsetState = panelOffsetState,
            interactiveHighlight = interactiveHighlight,
            pillHighlight = pillHighlight,
            pillShape = pillShape,
            colors = colors,
            isDark = isDark,
            isLtr = isLtr,
            content = content,
        )
    }
}

/**
 * 便捷包装组件：基于 [NavigationItem] 列表快速构建 Liquid Glass 悬浮底栏。
 */
@Composable
fun IosLiquidGlassNavigationBar(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onItemClick: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    mode: FloatingBottomBarMode = if (isRuntimeShaderSupported() && backdrop != null) FloatingBottomBarMode.LiquidGlass else FloatingBottomBarMode.Blur,
    colors: FloatingBottomBarColors = FloatingBottomBarDefaults.colors(),
    badge: (Int) -> (@Composable () -> Unit)? = { null },
    visible: Boolean = true,
    isAmoled: Boolean = false,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val onItemClickUpdated by rememberUpdatedState(onItemClick)
    val directSelector = remember { FloatingBottomBarDirectSelector() }

    val navBarBottomPadding = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
    val bottomPaddingValue = if (navBarBottomPadding != 0.dp) 8.dp + navBarBottomPadding else 20.dp

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(spring(dampingRatio = 0.85f, stiffness = 420f)) +
            scaleIn(spring(dampingRatio = 0.8f, stiffness = 420f), initialScale = 0.88f),
        exit = fadeOut(spring(dampingRatio = 0.9f, stiffness = 420f)) +
            scaleOut(spring(dampingRatio = 0.9f, stiffness = 420f), targetScale = 0.88f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomPaddingValue, start = 24.dp, end = 24.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(
                        min = AppConstants.Layout.FLOATING_BAR_MIN_WIDTH_DP.dp,
                        max = AppConstants.Layout.FLOATING_BAR_MAX_WIDTH_DP.dp,
                    )
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                FloatingBottomBar(
                    selectedIndex = { selectedIndex },
                    onSelected = { index ->
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onItemClickUpdated(index)
                    },
                    backdrop = backdrop,
                    tabsCount = items.size,
                    mode = mode,
                    colors = colors,
                    directSelector = directSelector,
                    isAmoled = isAmoled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items.forEachIndexed { index, item ->
                        FloatingBottomBarItem(
                            onClick = {
                                // 点击瞬间直驱指示器弹簧（零环回延迟），StateFlow 环回因值已达自动跳过。
                                directSelector(index)
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                onItemClickUpdated(index)
                            },
                            modifier = Modifier.semantics {
                                selected = index == selectedIndex
                            },
                        ) {
                            val currentBadge = badge(index)
                            if (currentBadge != null) {
                                BadgedBox(badge = { currentBadge() }) {
                                    Icon(
                                        modifier = Modifier.size(24.dp),
                                        imageVector = item.icon,
                                        contentDescription = null,
                                    )
                                }
                            } else {
                                Icon(
                                    modifier = Modifier.size(24.dp),
                                    imageVector = item.icon,
                                    contentDescription = null,
                                )
                            }
                            Text(
                                text = item.label,
                                fontSize = 11.sp,
                                fontWeight = if (index == selectedIndex) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
