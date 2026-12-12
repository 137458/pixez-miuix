package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import com.perol.pixez.shared.ui.state.UserDetailHeaderCollapseState
import com.perol.pixez.shared.ui.state.resolveCollapsedProfileHeaderTopPx
import com.perol.pixez.shared.ui.state.resolveContentClipTopPx
import com.perol.pixez.shared.ui.state.resolveGridTopScrollPx
import com.perol.pixez.shared.ui.state.resolveProfileHeaderVisibleClipTopPx

/**
 * 读取交错网格当前从内容顶部起算的垂直滚出像素，用于同步移出已吸顶的资料区。
 */
internal fun resolveGridTopScrollPx(gridState: LazyStaggeredGridState): Int {
    val visibleItems = gridState.layoutInfo.visibleItemsInfo
    val firstItemOffsetY = visibleItems.firstOrNull { it.index == 0 }?.offset?.y
    return resolveGridTopScrollPx(
        firstVisibleItemIndex = gridState.firstVisibleItemIndex,
        firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset,
        isVisibleItemsEmpty = visibleItems.isEmpty(),
        firstItemOffsetY = firstItemOffsetY,
    )
}

/**
 * 个人主页双皮肤共用的可折叠头部宿主：全屏滚动正文区 + 可滑入顶栏模糊区的资料区 +
 * 可选顶部渐进模糊层 + 吸顶主 TabRow。
 *
 * - 瀑布流正文区从屏幕顶部 `0` 起铺满全屏，并以活 [PaddingValues] 把「顶栏 + 可见资料区 + 主 TabRow」
 *   的高度注入网格 `contentPadding.top`，只在测量期读取，不触发每帧重组；
 * - 上滑时资料区随折叠偏移滑入顶栏后方接受顶部渐变模糊，主 TabRow 吸顶后画作继续向上穿过主 TabRow 与顶栏；
 * - [backdropSourceModifier] 仅包住正文与资料区，让 [topBlurOverlay] 与吸顶 [mainTabRow] 处于采样源之外，
 *   避免玻璃自采样。
 */
@Composable
internal fun UserDetailCollapsibleLayout(
    topPaddingProvider: () -> Dp,
    collapseState: UserDetailHeaderCollapseState,
    activeTabKey: Any,
    profileHeader: @Composable () -> Unit,
    mainTabRow: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    headerExtraNestedScroll: NestedScrollConnection? = null,
    activeGridTopScrollPxProvider: () -> Int = { 0 },
    backdropSourceModifier: Modifier = Modifier,
    topBlurOverlay: (@Composable (
        topPaddingPxProvider: () -> Int,
        visibleHeaderPxProvider: () -> Int,
        mainTabHeightPxProvider: () -> Int,
    ) -> Unit)? = null,
    onSuppressionChanged: (Boolean) -> Unit = {},
    content: @Composable (contentTopPadding: PaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    var mainTabHeightPx by remember { mutableIntStateOf(0) }

    // 切到未滚动过的 Tab 且资料区已折叠离场时，抑制资料区重新闪现进顶栏，直到用户下拉展开。
    var suppressCollapsedHeaderInTopBar by remember {
        mutableStateOf(
            !collapseState.isFullyExpanded &&
                collapseState.visibleHeaderHeightPx == 0 &&
                activeGridTopScrollPxProvider() == 0,
        )
    }
    var lastTabKey by remember { mutableStateOf(activeTabKey) }
    if (lastTabKey != activeTabKey) {
        lastTabKey = activeTabKey
        if (!collapseState.isFullyExpanded &&
            collapseState.visibleHeaderHeightPx == 0 &&
            activeGridTopScrollPxProvider() == 0
        ) {
            suppressCollapsedHeaderInTopBar = true
        }
    }
    if (collapseState.isFullyExpanded && suppressCollapsedHeaderInTopBar) {
        suppressCollapsedHeaderInTopBar = false
    }
    val currentOnSuppressionChanged by rememberUpdatedState(onSuppressionChanged)
    LaunchedEffect(suppressCollapsedHeaderInTopBar) {
        currentOnSuppressionChanged(suppressCollapsedHeaderInTopBar)
    }

    val headerDispatcher = remember { NestedScrollDispatcher() }
    val headerPassthroughConnection = remember { object : NestedScrollConnection {} }
    val headerScrollState = rememberScrollableState { delta ->
        if (delta == 0f) return@rememberScrollableState 0f
        val deltaOffset = Offset(0f, delta)
        val parentPre = headerDispatcher.dispatchPreScroll(deltaOffset, NestedScrollSource.UserInput)
        val preRemaining = deltaOffset - parentPre
        val extraPre = headerExtraNestedScroll?.onPreScroll(preRemaining, NestedScrollSource.UserInput) ?: Offset.Zero
        val afterPre = preRemaining.y - extraPre.y
        val selfConsumed = when {
            afterPre < 0f -> collapseState.onPreScroll(afterPre)
            afterPre > 0f -> collapseState.onPostScroll(afterPre)
            else -> 0f
        }
        val totalPreAndSelf = Offset(0f, parentPre.y + extraPre.y + selfConsumed)
        val childConsumedWithoutExtraPre = Offset(0f, parentPre.y + selfConsumed)
        val availableAfterSelf = afterPre - selfConsumed
        val parentPost = headerDispatcher.dispatchPostScroll(
            consumed = totalPreAndSelf,
            available = Offset(0f, availableAfterSelf),
            source = NestedScrollSource.UserInput,
        )
        val extraPost = headerExtraNestedScroll?.onPostScroll(
            consumed = childConsumedWithoutExtraPre + parentPost,
            available = Offset(0f, availableAfterSelf - parentPost.y),
            source = NestedScrollSource.UserInput,
        ) ?: Offset.Zero
        totalPreAndSelf.y + parentPost.y + extraPost.y
    }

    val liveContentPadding = remember(collapseState, density) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateTopPadding(): Dp {
                val extraPx = collapseState.visibleHeaderHeightPx + mainTabHeightPx
                return topPaddingProvider() + with(density) { extraPx.toDp() }
            }
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateBottomPadding() = 0.dp
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        // 1. 被采样层：仅包裹正文与资料区，确保顶部渐进模糊与吸顶玻璃 Tab 不自采样。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropSourceModifier),
        ) {
            // 1A. 瀑布流正文区（铺满全屏，资料区展开时裁在资料区下沿，吸顶后放开穿过顶栏区）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val clipTopPx = resolveContentClipTopPx(
                            topPaddingPx = topPaddingProvider().roundToPx().coerceAtLeast(0),
                            visibleHeaderHeightPx = collapseState.visibleHeaderHeightPx,
                        )
                        if (clipTopPx > 0) {
                            clipRect(top = clipTopPx.toFloat()) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    },
            ) {
                content(liveContentPadding)
            }

            // 1B. 唯一共享资料区：收起时滑入顶栏模糊区，吸顶后随网格滚出屏幕上方。
            val currentHeaderTopPx: () -> Int = {
                val topPx = with(density) { topPaddingProvider().roundToPx().coerceAtLeast(0) }
                val visibleHeaderPx = collapseState.visibleHeaderHeightPx
                val activeScrollPx = if (visibleHeaderPx == 0) activeGridTopScrollPxProvider() else 0
                resolveCollapsedProfileHeaderTopPx(
                    topPaddingPx = topPx,
                    offsetPx = collapseState.offsetPx,
                    visibleHeaderHeightPx = visibleHeaderPx,
                    activeGridTopScrollPx = activeScrollPx,
                    headerHeightPx = collapseState.maxCollapsePx,
                    suppressCollapsedHeaderInTopBar = suppressCollapsedHeaderInTopBar,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, currentHeaderTopPx()) }
                    .drawWithContent {
                        val visibleHeaderPx = collapseState.visibleHeaderHeightPx
                        if (suppressCollapsedHeaderInTopBar && visibleHeaderPx == 0) {
                            return@drawWithContent
                        }
                        val topPx = topPaddingProvider().roundToPx().coerceAtLeast(0)
                        val clipTopPx = resolveProfileHeaderVisibleClipTopPx(
                            topPaddingPx = topPx,
                            headerTopPx = currentHeaderTopPx(),
                            suppressCollapsedHeaderInTopBar = suppressCollapsedHeaderInTopBar,
                        )
                        if (clipTopPx > 0) {
                            clipRect(top = clipTopPx.toFloat()) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    }
                    .nestedScroll(headerPassthroughConnection, headerDispatcher)
                    .scrollable(
                        state = headerScrollState,
                        orientation = Orientation.Vertical,
                    )
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0))
                        collapseState.updateMaxCollapsePx(placeable.height)
                        layout(placeable.width, placeable.height) {
                            placeable.placeRelative(0, 0)
                        }
                    },
            ) {
                profileHeader()
            }
        }

        // 2. 顶部渐变模糊层（位于采样层之上、吸顶主 TabRow 与顶栏主体之下）
        if (topBlurOverlay != null) {
            topBlurOverlay(
                { with(density) { topPaddingProvider().roundToPx().coerceAtLeast(0) } },
                { collapseState.visibleHeaderHeightPx },
                { mainTabHeightPx },
            )
        }

        // 3. 「作品 / 收藏」主 TabRow：随资料区上移并在顶栏下沿吸顶，始终处于模糊层之上与采样层之外。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    val topPx = topPaddingProvider().roundToPx().coerceAtLeast(0)
                    IntOffset(0, topPx + collapseState.visibleHeaderHeightPx)
                }
                .onSizeChanged { size ->
                    if (mainTabHeightPx != size.height) {
                        mainTabHeightPx = size.height
                    }
                }
                .transitionTopBarOccluder(),
        ) {
            mainTabRow()
        }
    }
}
