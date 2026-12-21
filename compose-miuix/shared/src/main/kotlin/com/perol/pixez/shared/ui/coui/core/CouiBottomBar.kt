package com.perol.pixez.shared.ui.coui.core

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationBarActionStyle
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.ui.coui.component.COUI_NAVIGATION_BAR_MIN_SDK
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.LocalSharedBoundsRegistry
import com.perol.pixez.shared.ui.navigation.animation.LocalTransitionPageCoordinates
import com.perol.pixez.shared.ui.navigation.animation.SharedBoundsRegistry
import com.perol.pixez.shared.ui.navigation.animation.TransitionTarget
import com.perol.pixez.shared.ui.navigation.animation.containerTransitionBounds
import com.perol.pixez.shared.ui.navigation.animation.system.LocalSystemCardBackgroundColor
import com.perol.pixez.shared.ui.navigation.animation.system.LocalSystemCardTransitionCapable
import com.perol.pixez.shared.ui.navigation.animation.system.SystemIllustCardAnchorRegistry
import com.perol.pixez.shared.ui.navigation.animation.system.SystemIllustCardSource
import com.perol.pixez.shared.ui.navigation.animation.unclippedWindowRect
import com.perol.pixez.shared.ui.navigation.toTransitionTarget
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 浮动底栏的玻璃采样源（正文视口）。
 *
 * COUI 官方 [NavigationBar] 的材质会把「被遮挡的正文」作为背景源采样后重建出来，
 * 因此由皮肤宿主 [com.perol.pixez.shared.ui.skin.CouiSkinHost] 创建并下发；
 * 皮肤未开启或未提供采样源时为 null，底栏退回贴底简化栏。
 */
internal val LocalCouiFloatingBackdrop = compositionLocalOf<CouiBackdrop?> { null }

/** 底栏条目：标题、未选中图标与选中图标。 */
internal data class CouiBarItem(
    val title: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
)

/** 底栏左右两侧圆形附件配置。 */
internal data class CouiBarAccessory(
    val icon: ImageVector,
    val description: String,
    val onClick: () -> Unit,
    val transitionConfig: Config? = null,
)

private const val COUI_FLOATING_ACCESSORY_SIZE_DP = 56f
private const val COUI_FLOATING_ACCESSORY_RADIUS_DP = 28f
private const val COUI_FLOATING_BAR_HORIZONTAL_PADDING_DP = 16f
private const val COUI_FLOATING_BAR_TOP_PADDING_DP = 16f
private const val COUI_FLOATING_BAR_BOTTOM_PADDING_DP = 16f
private const val COUI_FLOATING_BAR_GESTURE_EXTRA_BOTTOM_DP = 8f
private const val COUI_FLOATING_CAPSULE_BASE_DP = 24f
private const val COUI_FLOATING_ITEM_WIDTH_DP = 70f
private const val COUI_FLOATING_ITEM_GAP_DP = 8f
private const val COUI_FLOATING_ACTION_RESERVE_DP = 136f

internal data class CouiOfficialAccessoryLayout(
    val leftBounds: Rect,
    val rightBounds: Rect,
)

/**
 * 按 COUI [NavigationBar] 的实际边距与居中最宽约束计算左右 56dp 圆形附件按钮的物理矩形。
 */
internal fun computeCouiOfficialNavigationBarAccessoryLayout(
    barWidthPx: Float,
    barHeightPx: Float,
    density: Float,
    layoutDirection: LayoutDirection,
    itemCount: Int,
    tappableLeftPx: Float = 0f,
    tappableRightPx: Float = 0f,
    tappableBottomPx: Float = 0f,
): CouiOfficialAccessoryLayout {
    if (barWidthPx <= 0f || barHeightPx <= 0f || density <= 0f) {
        return CouiOfficialAccessoryLayout(Rect.Zero, Rect.Zero)
    }
    val actionSizePx = COUI_FLOATING_ACCESSORY_SIZE_DP * density
    val horizontalPaddingPx = COUI_FLOATING_BAR_HORIZONTAL_PADDING_DP * density
    val topPaddingPx = COUI_FLOATING_BAR_TOP_PADDING_DP * density
    val bottomGapPx = if (tappableBottomPx > 0f) 0f else COUI_FLOATING_BAR_GESTURE_EXTRA_BOTTOM_DP * density
    val bottomPaddingPx = COUI_FLOATING_BAR_BOTTOM_PADDING_DP * density + tappableBottomPx + bottomGapPx

    val safeItemCount = itemCount.coerceAtLeast(0)
    val capsuleMaxWidthDp = COUI_FLOATING_CAPSULE_BASE_DP +
        COUI_FLOATING_ITEM_WIDTH_DP * safeItemCount +
        COUI_FLOATING_ITEM_GAP_DP * (safeItemCount - 1).coerceAtLeast(0)
    val maxRowWidthPx = (capsuleMaxWidthDp + COUI_FLOATING_ACTION_RESERVE_DP) * density
    val availableWidthPx = (barWidthPx - tappableLeftPx - tappableRightPx - horizontalPaddingPx * 2f).coerceAtLeast(0f)
    val rowWidthPx = min(availableWidthPx, maxRowWidthPx)
    val rowLeftPx = tappableLeftPx + horizontalPaddingPx + (availableWidthPx - rowWidthPx) / 2f
    val rowRightPx = rowLeftPx + rowWidthPx
    val rowTopPx = topPaddingPx + ((barHeightPx - topPaddingPx - bottomPaddingPx - actionSizePx).coerceAtLeast(0f) / 2f)

    val startRect = Rect(
        left = rowLeftPx,
        top = rowTopPx,
        right = rowLeftPx + actionSizePx,
        bottom = rowTopPx + actionSizePx,
    )
    val endRect = Rect(
        left = (rowRightPx - actionSizePx).coerceAtLeast(rowLeftPx),
        top = rowTopPx,
        right = rowRightPx,
        bottom = rowTopPx + actionSizePx,
    )
    return if (layoutDirection == LayoutDirection.Ltr) {
        CouiOfficialAccessoryLayout(leftBounds = startRect, rightBounds = endRect)
    } else {
        CouiOfficialAccessoryLayout(leftBounds = endRect, rightBounds = startRect)
    }
}

/** 判定是否具备走官方三主体浮动 [NavigationBar] 的条件。 */
internal fun shouldUseOfficialCouiNavigationBar(
    sdkInt: Int,
    isFloating: Boolean,
    hasBackdrop: Boolean,
    hasRenderer: Boolean,
): Boolean = sdkInt >= COUI_NAVIGATION_BAR_MIN_SDK && isFloating && hasBackdrop && hasRenderer

/**
 * 计算当前环境下是否实际以浮动底栏形态呈现（用于底栏内容留白与皮肤底栏模式对齐）。
 *
 * 口径按皮肤实际能力分判，且与两个布局设置页的开关门控严格一致：
 * - COUI：官方浮动 [NavigationBar] 依赖 API 34 的 [CouiFloatingRenderer]（AGSL RuntimeShader）
 *   与 backdrop 采样，低于 34 无论宽窄屏都只能退回贴底栏，因此 COUI 设置页在 API<34 置灰开关；
 * - MIUIX：浮动底栏在 RuntimeShader 不可用时有 Blur 兜底（FloatingBottomBar），
 *   API 31-33 同样可浮动，因此 MIUIX 设置页不置灰。
 * [isWideScreen] 不参与判定：宽屏不提供任何额外能力。
 */
internal fun resolveCouiEffectiveFloatingBottomBar(
    isCouiSkin: Boolean,
    sdkInt: Int,
    isWideScreen: Boolean,
    useFloatingBottomBar: Boolean,
): Boolean {
    if (!useFloatingBottomBar) return false
    return !isCouiSkin || sdkInt >= COUI_NAVIGATION_BAR_MIN_SDK
}

/**
 * COUI 底栏。
 *
 * API 34+ 且处于浮动模式且背景源与三主体 [CouiFloatingRenderer] 就绪时，直接装配官方
 * [NavigationBar]（左设置玻璃圆钮 + 中间 4 项胶囊 + 右主题色搜索圆钮）；
 * API 31-33、Shader 初始化失败或关闭「浮动底栏」时，退回官方 Demo 同款简洁贴底栏。
 */
@Composable
internal fun CouiBottomBar(
    items: List<CouiBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    isFloating: Boolean = true,
    visible: Boolean = true,
    leftAccessory: CouiBarAccessory? = null,
    rightAccessory: CouiBarAccessory? = null,
) {
    if (items.isEmpty()) return
    // 优先复用可见一级页已经录制的正文采样源，避免为浮动底栏再挂一整页离屏录制层。
    val backdrop = if (isFloating) {
        LocalCouiPageBackdropHolder.current.backdrop ?: LocalCouiFloatingBackdrop.current
    } else {
        null
    }
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    // NavigationBar 包含三块浮动材质，必须借用 surfaceCount=3 的专用 renderer。
    val renderer = if (
        Build.VERSION.SDK_INT >= COUI_NAVIGATION_BAR_MIN_SDK &&
        isFloating &&
        backdrop != null
    ) {
        rememberPooledCouiNavigationRenderer()
    } else {
        null
    }
    // 底栏直接挂在根层、在页面骨架之外：系统级转场位图垫底色需改为 COUI 表面色。
    CompositionLocalProvider(LocalSystemCardBackgroundColor provides CouiTheme.colorScheme.surface) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            shouldUseOfficialCouiNavigationBar(
                sdkInt = Build.VERSION.SDK_INT,
                isFloating = isFloating,
                hasBackdrop = backdrop != null,
                hasRenderer = renderer != null,
            ) &&
            backdrop != null &&
            renderer != null
        ) {
            CouiOfficialNavigationBar(
                items = items,
                onSelect = onSelect,
                pagerState = pagerState,
                backdrop = backdrop,
                renderer = renderer,
                visible = visible,
                leftAccessory = leftAccessory,
                rightAccessory = rightAccessory,
                modifier = modifier,
            )
        } else {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = modifier,
            ) {
                CouiPlainDockedBottomBar(
                    items = items,
                    selectedIndex = safeIndex,
                    onSelect = onSelect,
                    leftAccessory = leftAccessory,
                    rightAccessory = rightAccessory,
                )
            }
        }
    }
}

@Stable
private class CouiOfficialAccessoryAnchorHandle(
    val target: TransitionTarget?,
    val owner: Any,
    private val registry: SharedBoundsRegistry,
    private val systemSource: SystemIllustCardSource?,
    private val page: com.perol.pixez.shared.ui.navigation.animation.TransitionPageCoordinates?,
) {
    var coordinates: LayoutCoordinates? = null

    fun updatePosition(coords: LayoutCoordinates, visible: Boolean) {
        coordinates = coords
        systemSource?.coordinates = coords
        publishBounds(coords = coords, visible = visible, activateOwner = false)
    }

    fun activate(visible: Boolean) {
        if (!visible || target == null) return
        systemSource?.let { SystemIllustCardAnchorRegistry.markTouched(it) }
        publishBounds(coords = coordinates, visible = visible, activateOwner = true)
    }

    private fun publishBounds(
        coords: LayoutCoordinates?,
        visible: Boolean,
        activateOwner: Boolean,
    ) {
        if (!visible || target == null) return
        val sourceCoordinates = coords ?: return
        val rect = if (page == null) {
            sourceCoordinates.unclippedWindowRect()
        } else {
            page.stationaryWindowRect(sourceCoordinates)
        } ?: return
        registry.putTarget(
            target = target,
            rect = rect,
            cornerRadiusDp = COUI_FLOATING_ACCESSORY_RADIUS_DP,
            safeViewport = null,
            safeViewportProvider = null,
            owner = owner,
            activateOwner = activateOwner,
            pageKey = page?.pageKey,
        )
    }
}

private fun CouiBarAccessory.toNavigationBarAction(
    handle: CouiOfficialAccessoryAnchorHandle,
    visible: Boolean,
    style: CouiNavigationBarActionStyle,
): CouiNavigationBarAction = CouiNavigationBarAction(
    icon = icon,
    contentDescription = description,
    onClick = {
        handle.activate(visible = visible)
        onClick()
    },
    style = style,
)

@Composable
private fun rememberCouiAccessoryAnchorHandle(
    accessory: CouiBarAccessory?,
    visible: Boolean,
): CouiOfficialAccessoryAnchorHandle {
    val registry = LocalSharedBoundsRegistry.current
    val page = LocalTransitionPageCoordinates.current
    val pageCoordinatesReady = page?.coordinates != null
    val view = LocalView.current
    val density = LocalDensity.current
    val backgroundColorArgb = CouiTheme.colorScheme.surface.toArgb()
    val systemCapable = LocalSystemCardTransitionCapable.current
    val target = accessory?.transitionConfig?.toTransitionTarget()
    val cornerRadiusPx = with(density) { COUI_FLOATING_ACCESSORY_RADIUS_DP.dp.toPx() }
    val systemSource = remember(target, view, systemCapable) {
        if (target != null && systemCapable) {
            SystemIllustCardSource(
                target = target,
                view = view,
                cornerRadiusPx = cornerRadiusPx,
                backgroundColorArgb = backgroundColorArgb,
                layer = null,
            )
        } else {
            null
        }
    }
    SideEffect {
        systemSource?.cornerRadiusPx = cornerRadiusPx
        systemSource?.backgroundColorArgb = backgroundColorArgb
    }
    val handle = remember(target, registry, systemSource, page?.pageKey, pageCoordinatesReady) {
        CouiOfficialAccessoryAnchorHandle(
            target = target,
            owner = Any(),
            registry = registry,
            systemSource = systemSource,
            page = page,
        )
    }
    DisposableEffect(systemSource, visible) {
        if (visible && systemSource != null) {
            SystemIllustCardAnchorRegistry.attach(systemSource)
        }
        onDispose {
            if (systemSource != null) {
                SystemIllustCardAnchorRegistry.detach(systemSource)
            }
        }
    }
    LaunchedEffect(visible, target, handle.owner, page?.pageKey) {
        if (!visible && target != null) {
            registry.removeTargetOwner(target, handle.owner, page?.pageKey)
        }
    }
    return handle
}

@Composable
private fun CouiOfficialAccessoryAnchors(
    slots: List<Pair<CouiOfficialAccessoryAnchorHandle, Rect>>,
    visible: Boolean,
) {
    if (!visible) return
    slots.forEach { (handle, bounds) ->
        if (handle.target == null || bounds.width <= 0f || bounds.height <= 0f) return@forEach
        // 放在 NavigationBar 底层：无点击/语义修饰符，不截获触控，仅向双转场注册表同步按钮物理矩形。
        Box(
            modifier = Modifier
                .absoluteOffset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                .size(COUI_FLOATING_ACCESSORY_SIZE_DP.dp)
                .onPlaced { coords -> handle.updatePosition(coords, visible = true) }
                .onGloballyPositioned { coords -> handle.updatePosition(coords, visible = true) },
        )
    }
}

/** 官方三主体浮动底栏（API 34+）：材质、融球、拖拽预选与系统手势安全区全部交由 [NavigationBar]。 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun CouiOfficialNavigationBar(
    items: List<CouiBarItem>,
    onSelect: (Int) -> Unit,
    pagerState: PagerState,
    backdrop: CouiBackdrop,
    renderer: CouiFloatingRenderer,
    visible: Boolean,
    leftAccessory: CouiBarAccessory?,
    rightAccessory: CouiBarAccessory?,
    modifier: Modifier = Modifier,
) {
    val navItems = remember(items) {
        items.map { item ->
            CouiNavigationItem(
                title = item.title,
                icon = item.icon,
                selectedIcon = item.selectedIcon,
            )
        }
    }
    val leftHandle = rememberCouiAccessoryAnchorHandle(leftAccessory, visible)
    val rightHandle = rememberCouiAccessoryAnchorHandle(rightAccessory, visible)
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val tappable = WindowInsets.tappableElement
    val tappableLeftPx = tappable.getLeft(density, layoutDirection).toFloat()
    val tappableRightPx = tappable.getRight(density, layoutDirection).toFloat()
    val tappableBottomPx = tappable.getBottom(density).toFloat()
    val accessoryLayout = remember(
        barSize,
        density.density,
        layoutDirection,
        items.size,
        tappableLeftPx,
        tappableRightPx,
        tappableBottomPx,
    ) {
        if (barSize.width > 0 && barSize.height > 0) {
            computeCouiOfficialNavigationBarAccessoryLayout(
                barWidthPx = barSize.width.toFloat(),
                barHeightPx = barSize.height.toFloat(),
                density = density.density,
                layoutDirection = layoutDirection,
                itemCount = items.size,
                tappableLeftPx = tappableLeftPx,
                tappableRightPx = tappableRightPx,
                tappableBottomPx = tappableBottomPx,
            )
        } else {
            null
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { barSize = it }
            .pointerInput(visible, accessoryLayout, leftHandle, rightHandle) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val layout = accessoryLayout ?: return@awaitEachGesture
                    if (!visible) return@awaitEachGesture
                    when {
                        leftHandle.target != null && layout.leftBounds.contains(down.position) ->
                            leftHandle.activate(visible = true)
                        rightHandle.target != null && layout.rightBounds.contains(down.position) ->
                            rightHandle.activate(visible = true)
                    }
                }
            },
    ) {
        if (accessoryLayout != null) {
            CouiOfficialAccessoryAnchors(
                slots = listOf(
                    leftHandle to accessoryLayout.leftBounds,
                    rightHandle to accessoryLayout.rightBounds,
                ),
                visible = visible,
            )
        }
        // 轮廓光模式使用低高度投影，避免官方三主体默认 350px 软阴影在滚动时持续合成三份大纹理；
        // 视觉上仍是 COUI 的玻璃胶囊，只是投影更收敛，主页帧率优先。
        CompositionLocalProvider(LocalCouiContourGlowEnabled provides true) {
            NavigationBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                backdrop = backdrop,
                renderer = renderer,
                items = navItems,
                selectedIndex = pagerState.targetPage,
                showSelectionIndicator = true,
                pagerState = pagerState,
                hapticFeedbackEnabled = true,
                visible = visible,
                leftAction = leftAccessory?.toNavigationBarAction(
                    handle = leftHandle,
                    visible = visible,
                    style = CouiNavigationBarDefaults.transparentActionStyle(),
                ),
                rightAction = rightAccessory?.toNavigationBarAction(
                    handle = rightHandle,
                    visible = visible,
                    style = CouiNavigationBarDefaults.coloredActionStyle(),
                ),
                dark = CouiTheme.isDark,
                lightColor = Color.White,
                onSelection = onSelect,
            )
        }
    }
}

/** 官方 Demo 同款简洁贴底栏：供关闭浮动底栏或 API 31-33 降级时使用，首尾对称保留设置与搜索入口。 */
@Composable
private fun CouiPlainDockedBottomBar(
    items: List<CouiBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    leftAccessory: CouiBarAccessory?,
    rightAccessory: CouiBarAccessory?,
    modifier: Modifier = Modifier,
) {
    val dark = CouiTheme.isDark
    val scheme = CouiTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(scheme.outlineVariant),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 4.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftAccessory != null) {
                CouiDockedAccessoryItem(accessory = leftAccessory, dark = dark)
            }
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val source = remember { MutableInteractionSource() }
                val tint = if (selected) scheme.accent else scheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CouiCapsuleShape)
                        .couiNavigationFeedback(dark = dark, interactionSource = source)
                        .selectable(
                            selected = selected,
                            interactionSource = source,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = item.title,
                        style = TextStyle(
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = tint,
                            textAlign = TextAlign.Center,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (rightAccessory != null) {
                CouiDockedAccessoryItem(accessory = rightAccessory, dark = dark)
            }
        }
    }
}

@Composable
private fun RowScope.CouiDockedAccessoryItem(
    accessory: CouiBarAccessory,
    dark: Boolean,
) {
    val scheme = CouiTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val tint = scheme.onSurfaceVariant
    val transitionModifier = accessory.transitionConfig?.let { config ->
        Modifier.containerTransitionBounds(
            config = config,
            cornerRadius = 24.dp,
            respectSafeViewport = false,
        )
    } ?: Modifier
    Column(
        modifier = Modifier
            .weight(1f)
            .then(transitionModifier)
            .clip(CouiCapsuleShape)
            .couiNavigationFeedback(dark = dark, interactionSource = source)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = accessory.onClick,
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = accessory.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            text = accessory.description,
            style = TextStyle(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = tint,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
