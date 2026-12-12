package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import com.perol.pixez.shared.ui.state.UserDetailHeaderCollapseState
import kotlin.math.roundToInt

/**
 * 个人主页双皮肤共用的可折叠头部宿主：顶部实时顶栏留白 + 唯一共享资料区 + 吸顶主 TabRow + 下方页签内容。
 *
 * - [topPaddingProvider] 只在布局测量阶段读取，折叠顶栏高度逐帧变化时不会触发每帧组合期重组；
 * - 资料区自身支持垂直拖拽并通过 [NestedScrollDispatcher] 联动外层顶栏折叠/展开，不与横向 TabRow 手势冲突；
 * - 仅依赖 Compose Foundation/UI 原语，不含任何皮肤特定导入，MIUIX 与 COUI 共用。
 */
@Composable
internal fun UserDetailCollapsibleLayout(
    topPaddingProvider: () -> Dp,
    collapseState: UserDetailHeaderCollapseState,
    profileHeader: @Composable () -> Unit,
    mainTabRow: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    headerExtraNestedScroll: NestedScrollConnection? = null,
    content: @Composable () -> Unit,
) {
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
        val availableAfterSelf = afterPre - selfConsumed
        val parentPost = headerDispatcher.dispatchPostScroll(
            consumed = totalPreAndSelf,
            available = Offset(0f, availableAfterSelf),
            source = NestedScrollSource.UserInput,
        )
        val extraPost = headerExtraNestedScroll?.onPostScroll(
            consumed = totalPreAndSelf + parentPost,
            available = Offset(0f, availableAfterSelf - parentPost.y),
            source = NestedScrollSource.UserInput,
        ) ?: Offset.Zero
        totalPreAndSelf.y + parentPost.y + extraPost.y
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 顶栏高度随滚动折叠变化：在布局阶段读取，避免组合期读取造成瀑布流每帧重组。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val topPx = topPaddingProvider().roundToPx().coerceAtLeast(0)
                    val placeable = measurable.measure(
                        constraints.copy(minWidth = constraints.maxWidth, minHeight = topPx, maxHeight = topPx),
                    )
                    layout(placeable.width, topPx) {
                        placeable.placeRelative(0, 0)
                    }
                },
        )

        // 唯一共享资料区：随上滑平滑收起出屏幕，切换「作品 / 收藏」始终保留同一位置与展开比例。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .nestedScroll(headerPassthroughConnection, headerDispatcher)
                .scrollable(
                    state = headerScrollState,
                    orientation = Orientation.Vertical,
                )
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    collapseState.updateMaxCollapsePx(placeable.height)
                    val visibleHeight = collapseState.visibleHeaderHeightPx
                    layout(placeable.width, visibleHeight) {
                        placeable.placeRelative(0, collapseState.offsetPx.roundToInt())
                    }
                },
        ) {
            profileHeader()
        }

        // 「作品 / 收藏」主 TabRow：资料区收起后紧贴顶栏吸顶，并标记为转场安全视口上边界。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .transitionTopBarOccluder(),
        ) {
            mainTabRow()
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}
