package com.perol.pixez.shared.ui.coui.component

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.segmentbutton.CouiSegmentedControlDefaults
import com.itos.coui.segmentbutton.SegmentedControl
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
 * 分段栏外观变体：尺寸档位与是否采样正文玻璃。
 * 同一屏的所有分段栏必须使用同一个变体，上下两行才会呈现同样的高度、颜色、文字与按压反馈。
 */
internal data class CouiSegmentVariant(
    val small: Boolean,
    val sampleBackdrop: Boolean,
)

/**
 * 按整屏事实解析分段栏变体，调用方不得按行的位置分别传参。
 *
 * [sharedBackdropAvailable] 为真表示页面顶栏槽内提供正文采样源；
 * [anyRowInsideBackdropContent] 为真表示该屏存在随正文滚动的分段栏 —— 它位于采样内容内部，
 * 采样会录到自身而不可用，此时整屏统一不透明，避免上下两行一个玻璃一个填色。
 */
internal fun resolveCouiSegmentVariant(
    small: Boolean,
    sharedBackdropAvailable: Boolean,
    anyRowInsideBackdropContent: Boolean,
): CouiSegmentVariant = CouiSegmentVariant(
    small = small,
    sampleBackdrop = sharedBackdropAvailable && !anyRowInsideBackdropContent,
)

/**
 * 胶囊分段选择：
 * - API 34+ 委托给 COUI 库官方 [SegmentedControl]（支持拖选、弹性阻尼与微光）；
 * - API 31-33 退化为等分胶囊实现（带按压缩放与凝光），色值与文字样式同样取官方默认值。
 *
 * [variant] 决定尺寸档位与是否采样正文；不采样时采用官方不透明分组填色，
 * 可安全放进滚动列表、卡片或弹窗内。
 */
@Composable
internal fun CouiSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    variant: CouiSegmentVariant,
    enabled: Boolean = true,
    commitOnRelease: Boolean = true,
) {
    val clampedIndex = clampCouiTabIndex(selectedIndex, items.size)
    if (clampedIndex < 0) return
    // 只有变体允许采样时才读取正文采样源：采样内容内部的分段栏读到的源包含自身，不能使用。
    val backdrop = if (variant.sampleBackdrop) LocalCouiSharedBackdrop.current else null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        CouiLibrarySegmentedControl(
            items = items,
            selectedIndex = clampedIndex,
            onSelect = onSelect,
            modifier = modifier,
            small = variant.small,
            enabled = enabled,
            backdrop = backdrop,
            commitOnRelease = commitOnRelease,
        )
        return
    }
    CouiFallbackSegmentedTabs(
        items = items,
        selectedIndex = clampedIndex,
        onSelect = onSelect,
        modifier = modifier,
        small = variant.small,
        enabled = enabled,
    )
}

/**
 * 固定在顶栏下方的分段胶囊栏：只负责页边距，内容与 [CouiSegmentedTabs] 是同一实现。
 */
@Composable
internal fun CouiTopBarSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    variant: CouiSegmentVariant,
    enabled: Boolean = true,
    commitOnRelease: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 6.dp),
    ) {
        CouiSegmentedTabs(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            variant = variant,
            enabled = enabled,
            commitOnRelease = commitOnRelease,
        )
    }
}

/**
 * 顶栏下方可横向滚动的分类 TabRow：
 * - API 34+ 且位于 `topBar` 采样作用域（[LocalCouiBackdrop] 非空且存在有效显示器）时，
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
private fun CouiLibrarySegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    small: Boolean,
    enabled: Boolean,
    backdrop: CouiBackdrop?,
    commitOnRelease: Boolean,
) {
    val renderer = rememberPooledCouiFloatingRenderer(enabled = backdrop != null)
    val effectiveBackdrop = if (renderer != null) backdrop else null
    SegmentedControl(
        modifier = modifier.fillMaxWidth(),
        labels = items,
        selectedIndex = selectedIndex,
        onSelected = onSelect,
        backdrop = effectiveBackdrop,
        dark = CouiTheme.isDark,
        enabled = enabled,
        small = small,
        commitOnRelease = commitOnRelease,
        renderer = renderer,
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
private fun CouiFallbackSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    small: Boolean,
    enabled: Boolean,
) {
    val colors = CouiTheme.colorScheme
    // 与官方 SegmentedControl 同源：文字样式、容器色、指示器色都取官方默认值，
    // 低版本与 API 34+ 的分段栏因此是同一套外观。
    val labelStyle = CouiSegmentedControlDefaults.textStyle()
    val dark = CouiTheme.isDark
    val containerColor = CouiSegmentedControlDefaults.containerColor(dark)
    val indicatorColor = CouiSegmentedControlDefaults.indicatorColor(dark)
    // 官方内部尺寸：常规 40dp / 内边距 4dp，小号 32dp / 内边距 2dp。
    val capsuleHeight = if (small) 32.dp else 40.dp
    val containerPadding = if (small) 2.dp else 4.dp
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val tabsCount = items.size
    // 官方控件的标签色不随选中变化，选中态由指示器表达；禁用时整体降透明度。
    val labelColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(CouiCapsuleShape)
            .background(containerColor)
            .padding(containerPadding)
            .selectableGroup(),
    ) {
        if (tabsCount <= 0) return@BoxWithConstraints
        val spacing = containerPadding
        val rawItemWidth = (maxWidth - spacing * (tabsCount - 1)) / tabsCount
        val itemWidth = if (rawItemWidth < 0.dp) 0.dp else rawItemWidth
        val targetOffset = (itemWidth + spacing) * selectedIndex
        // 与官方 SegmentedControl 同语义：选中指示器滑动过渡，而不是直接替换底色；
        // 临界阻尼保证切换与松手都不回弹过冲。
        val animatedOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = spring(dampingRatio = 1f, stiffness = 420f),
            label = "coui_segment_indicator_offset",
        )
        if (itemWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .offset(x = if (isLtr) animatedOffset else maxWidth - animatedOffset - itemWidth)
                    .width(itemWidth)
                    .height(capsuleHeight)
                    .clip(CouiCapsuleShape)
                    .background(indicatorColor),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(capsuleHeight),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            items.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val press = rememberCouiPressMotion()
                val interaction = remember { MutableInteractionSource() }
                val (lightInput, drawLight) = rememberCouiSpotlight(
                    interactive = enabled,
                    preset = SpotlightPreset.ChipTab,
                    dark = dark,
                    color = if (selected) colors.accent else colors.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(capsuleHeight)
                        .graphicsLayer {
                            scaleX = press.scale.value
                            scaleY = press.scale.value
                        }
                        .clip(CouiCapsuleShape)
                        .then(lightInput)
                        .drawBehind { drawLight?.invoke(this) }
                        .couiPressMotion(press = press, enabled = enabled, cancelOnConsumedMove = false)
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = label,
                        style = labelStyle,
                        color = { labelColor },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }
    }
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
