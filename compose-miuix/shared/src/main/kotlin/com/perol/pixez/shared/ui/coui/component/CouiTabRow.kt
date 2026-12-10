package com.perol.pixez.shared.ui.coui.component

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingShadow
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.segmentbutton.CouiSegmentedControlDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.ui.coui.core.LocalCouiSharedBackdrop
import com.perol.pixez.shared.ui.coui.core.rememberPooledCouiFloatingRenderer
import com.perol.pixez.shared.ui.coui.core.rememberPooledCouiFloatingRenderers

/** 将页签选中下标钳制到合法区间，列表为空时返回 -1。 */
internal fun clampCouiTabIndex(selectedIndex: Int, itemCount: Int): Int =
    if (itemCount <= 0) -1 else selectedIndex.coerceIn(0, itemCount - 1)

/** 在多项分类中校验选中的 key，缺失时回落到首项，防止官方 ChipTabRow 断言失败。 */
internal fun resolveCouiChipTabKey(selectedKey: String, chips: List<CouiFilterChip>): String? {
    if (chips.isEmpty()) return null
    return if (chips.any { it.key == selectedKey }) selectedKey else chips.first().key
}

/**
 * 胶囊分段选择：
 * - 指示器由本组件自管，首次组合直接落位、之后每次切换都走弹簧动画，
 *   不依赖库内控件按几何重算决定动画或直接吸附；
 * - 每段等宽固定，指示器宽度恒定，切换时不会因目标段文本宽度而放大；
 * - Android 14 及以上且提供页面正文采样源时使用库的凝光玻璃表面，否则使用普通分组填色。
 *
 * [backdrop] 默认为空，采用官方不透明分组填色，可安全放进滚动列表、卡片或弹窗内；
 * 放在顶栏 [topBarBottom] 槽位时通过 [CouiTopBarSegmentedTabs] 传入正文兄弟源开启毛玻璃模糊。
 */
@Composable
internal fun CouiSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    enabled: Boolean = true,
    backdrop: CouiBackdrop? = null,
    commitOnRelease: Boolean = true,
    initialSelectedIndex: Int = selectedIndex,
) {
    val clampedIndex = clampCouiTabIndex(selectedIndex, items.size)
    if (clampedIndex < 0) return
    CouiSegmentedTabsImpl(
        items = items,
        selectedIndex = clampedIndex,
        initialSelectedIndex = initialSelectedIndex.coerceIn(0, items.lastIndex),
        onSelect = onSelect,
        modifier = modifier,
        small = small,
        enabled = enabled,
        backdrop = backdrop,
        commitOnRelease = commitOnRelease,
    )
}

/**
 * 固定在顶栏下方的分段胶囊栏：
 * 放置在 `Scaffold` 的 `topBarBottom` 槽位内，直接消费官方 [LocalCouiSharedBackdrop] 采样滚动正文，
 * Android 14 及以上呈现原厂透明模糊，低版本退化为等分胶囊。
 */
@Composable
internal fun CouiTopBarSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    enabled: Boolean = true,
    commitOnRelease: Boolean = true,
) {
    val backdrop = LocalCouiSharedBackdrop.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 6.dp),
    ) {
        CouiSegmentedTabs(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            small = small,
            enabled = enabled,
            backdrop = backdrop,
            commitOnRelease = commitOnRelease,
        )
    }
}

@Composable
private fun CouiSegmentedTabsImpl(
    items: List<String>,
    selectedIndex: Int,
    initialSelectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    small: Boolean,
    enabled: Boolean,
    backdrop: CouiBackdrop?,
    commitOnRelease: Boolean,
) {
    val colors = CouiTheme.colorScheme
    val dark = CouiTheme.isDark
    val labelStyle = CouiSegmentedControlDefaults.textStyle()
    val capsuleHeight = if (small) 32.dp else 40.dp
    val containerPadding = if (small) 2.dp else 4.dp
    val containerColor = CouiSegmentedControlDefaults.containerColor(dark)
    val indicatorColor = CouiSegmentedControlDefaults.indicatorColor(dark)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    // 首个实例按 initialSelectedIndex 落位再滑向当前项：同一页头被拆成多份组合时，首次切换也有动画。
    val indicator = remember { Animatable(initialSelectedIndex.toFloat()) }
    var dragPreviewIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragging by remember { mutableStateOf(false) }
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    LaunchedEffect(dragPreviewIndex) {
        if (indicator.value != dragPreviewIndex.toFloat()) {
            indicator.animateTo(
                targetValue = dragPreviewIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
            )
        }
    }
    LaunchedEffect(selectedIndex, dragging) {
        if (!dragging) dragPreviewIndex = selectedIndex
    }

    val glassBackdrop = backdrop?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE }
    val renderer = if (glassBackdrop != null) rememberPooledCouiFloatingRenderer() else null
    val useGlass = glassBackdrop != null && renderer != null
    val contentLayer = if (useGlass) rememberGraphicsLayer() else null
    var bounds by remember { mutableStateOf(IntSize.Zero) }

    val drawIndicator: DrawScope.(Color) -> Unit = { color ->
        val paddingPx = with(density) { containerPadding.toPx() }
        val segmentWidth = ((size.width - paddingPx * 2f) / items.size).coerceAtLeast(0f)
        val pillHeight = with(density) { capsuleHeight.toPx() }
        val offset = indicator.value.coerceIn(0f, (items.size - 1).toFloat()) * segmentWidth
        val logicalLeft = paddingPx + offset
        val left = if (layoutDirection == LayoutDirection.Rtl) {
            size.width - logicalLeft - segmentWidth
        } else {
            logicalLeft
        }
        drawRoundRect(
            color = color,
            topLeft = Offset(left, paddingPx),
            size = Size(segmentWidth, pillHeight),
            cornerRadius = CornerRadius(pillHeight / 2f),
        )
    }

    val barModifier = if (contentLayer != null) {
        Modifier
            .onSizeChanged { bounds = it }
            .couiGlassSurface(
                backdrop = checkNotNull(glassBackdrop),
                renderer = checkNotNull(renderer),
                bounds = bounds,
                contentLayer = contentLayer,
            ) { clip ->
                clipPath(clip) { drawIndicator(indicatorColor) }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(capsuleHeight + containerPadding * 2)
            .then(barModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (contentLayer != null) {
                        Modifier
                            .drawWithContent {
                                contentLayer.record { this@drawWithContent.drawContent() }
                            }
                            .clip(CouiCapsuleShape)
                    } else {
                        Modifier
                            .clip(CouiCapsuleShape)
                            .background(containerColor)
                            .drawBehind { drawIndicator(indicatorColor) }
                    },
                )
                .padding(horizontal = containerPadding, vertical = containerPadding)
                .selectableGroup()
                .pointerInput(items.size, enabled, commitOnRelease, layoutDirection) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val segment = size.width / items.size.toFloat()
                        fun hit(x: Float): Int {
                            val logical = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
                            return (logical / segment).toInt().coerceIn(0, items.size - 1)
                        }
                        var current = hit(down.position.x)
                        var isDrag = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                if (!isDrag) {
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        isDrag = true
                                        dragging = true
                                        change.consume()
                                    }
                                } else {
                                    change.consume()
                                    val target = hit(change.position.x)
                                    if (target != current) {
                                        current = target
                                        dragPreviewIndex = target
                                        if (!commitOnRelease) currentOnSelect(target)
                                    }
                                }
                            }
                        } finally {
                            dragging = false
                            if (isDrag) {
                                if (commitOnRelease && current != currentSelectedIndex) currentOnSelect(current)
                            } else {
                                if (current != currentSelectedIndex) currentOnSelect(current)
                            }
                            dragPreviewIndex = current
                        }
                    }
                },
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    val press = rememberCouiPressMotion()
                    val textColor = colors.onSurface
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = press.scale.value
                                scaleY = press.scale.value
                            }
                            .clip(CouiCapsuleShape)
                            .couiPressMotion(press = press, enabled = enabled, cancelOnConsumedMove = false)
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                this.selected = selected
                                if (enabled) {
                                    onClick {
                                        onSelect(index)
                                        true
                                    }
                                }
                            }
                            .onKeyEvent { event ->
                                if (!enabled) return@onKeyEvent false
                                val isActivationKey = event.key == Key.Enter ||
                                    event.key == Key.NumPadEnter ||
                                    event.key == Key.Spacebar
                                if (isActivationKey && event.type == KeyEventType.KeyUp) {
                                    onSelect(index)
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusable(enabled),
                        contentAlignment = Alignment.Center,
                    ) {                        BasicText(
                            text = label,
                            style = labelStyle,
                            color = {
                                if (enabled) textColor else textColor.copy(alpha = 0.38f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 凝光玻璃容器：复用对象池中的单主体渲染器与官方分段材质，
 * 指示器在材质之后、文字之前绘制，保证选中块与文字层叠顺序与官方一致。
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun Modifier.couiGlassSurface(
    backdrop: CouiBackdrop,
    renderer: CouiFloatingRenderer,
    bounds: IntSize,
    contentLayer: GraphicsLayer,
    indicator: DrawScope.(Path) -> Unit,
): Modifier {
    val dark = CouiTheme.isDark
    val material = remember(dark) { CouiSegmentedControlDefaults.material(dark) }
    val shadow = remember {
        CouiFloatingShadow(0f, Color.Transparent, 0f, 0f, 0f, Color.Transparent, Rect.Zero, 0f)
    }
    val contourEnabled = LocalCouiContourGlowEnabled.current
    return this
        .couiFloatingSurface(
            backdrop = backdrop,
            renderer = renderer,
            material = material,
            shadow = shadow,
            shape = CouiCapsuleShape,
            contentLayer = contentLayer,
            contourGlowEnabled = contourEnabled,
            foregroundComposition = true,
            beforeContent = { clip -> clipPath(clip) { indicator(clip) } },
        ) {
            CouiFloatingSurface(
                bounds = Rect(Offset.Zero, Size(bounds.width.toFloat(), bounds.height.toFloat())),
                cornerWeight = 1f,
            )
        }
}

/**
 * 顶栏下方可横向滚动的分类 TabRow：
 * - API 34+ 且位于 `topBar` 采样作用域（[LocalCouiSharedBackdrop] 非空且存在有效显示器）时，
 *   调用官方 [ChipTabRow]（含原厂凝光玻璃、边缘羽化、物理阻尼滚动与自动滚入选中项）；
 * - 低版本或无独立兄弟背景源时，退化为 32dp 轻量滚动胶囊轨，保持低高度占比与一致选中色。
 */
@Composable
internal fun CouiChipTabRow(
    chips: List<CouiFilterChip>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveKey = resolveCouiChipTabKey(selectedKey, chips) ?: return
    val backdrop = LocalCouiSharedBackdrop.current
    val display = LocalView.current.display
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && backdrop != null && display != null) {
        CouiLibraryChipTabRow(
            chips = chips,
            selectedKey = effectiveKey,
            onSelect = onSelect,
            backdrop = backdrop,
            modifier = modifier,
        )
        return
    }
    CouiFallbackChipTabRow(
        chips = chips,
        selectedKey = effectiveKey,
        onSelect = onSelect,
        modifier = modifier,
    )
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@Composable
private fun CouiLibraryChipTabRow(
    chips: List<CouiFilterChip>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    backdrop: CouiBackdrop,
    modifier: Modifier,
) {
    val items = remember(chips) {
        chips.map { chip -> CouiChipTabItem(key = chip.key, label = chip.label) }
    }
    val renderers = rememberPooledCouiFloatingRenderers(items.size)
    if (renderers == null) {
        CouiFallbackChipTabRow(
            chips = chips,
            selectedKey = selectedKey,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    ChipTabRow(
        modifier = modifier.fillMaxWidth(),
        items = items,
        selectedKey = selectedKey,
        onSelectedKeyChange = { key ->
            val targetKey = key as? String ?: return@ChipTabRow
            onSelect(targetKey)
        },
        backdrop = backdrop,
        dark = CouiTheme.isDark,
        renderers = renderers,
    )
}

@Composable
private fun CouiFallbackChipTabRow(
    chips: List<CouiFilterChip>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val colors = CouiTheme.colorScheme
    val labelStyle = rememberCouiTextStyle(CouiTextKind.ItemSummary)
    val dark = CouiTheme.isDark
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        contentPadding = PaddingValues(horizontal = CouiPageDefaults.horizontalMargin, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chips, key = { it.key }) { chip ->
            val selected = chip.key == selectedKey
            val interaction = remember { MutableInteractionSource() }
            val (lightInput, drawLight) = rememberCouiSpotlight(
                interactive = true,
                preset = SpotlightPreset.ChipTab,
                dark = dark,
                color = if (selected) colors.onAccent else colors.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CouiCapsuleShape)
                    .background(if (selected) colors.accent else colors.container)
                    .then(lightInput)
                    .drawBehind { drawLight?.invoke(this) }
                    .couiPressFeedback(interaction, list = false)
                    .selectable(
                        selected = selected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(chip.key) },
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                val textColor = if (selected) colors.onAccent else colors.onSurfaceVariant
                BasicText(
                    text = chip.label,
                    style = labelStyle,
                    color = { textColor },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
