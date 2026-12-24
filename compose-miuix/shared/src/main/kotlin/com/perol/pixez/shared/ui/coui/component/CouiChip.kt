package com.perol.pixez.shared.ui.coui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.chip.CouiChipDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme

/** COUI 分类条（[CouiChipTabRow]）的数据项。 */
internal data class CouiFilterChip(
    val key: String,
    val label: String,
)

/** COUI action capsule that keeps vertical scrolling available to its parent. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CouiActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = CouiChipDefaults.colors()
    val interactionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .clip(CouiCapsuleShape)
            .background(colors.container)
            .couiPressFeedback(interactionSource, list = false)
            .then(clickModifier)
            .widthIn(min = 52.dp, max = 300.dp)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            kind = CouiTextKind.Chip,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * COUI 辅助胶囊：可独立选中，用于作品标签、互不排斥的快捷筛选（排序、AI 过滤、筛选入口）与面包屑。
 * 互斥单选的页签与分类栏统一使用 [CouiSegmentedTabs] / [CouiTopBarSegmentedTabs] / [CouiChipTabRow]。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CouiAssistChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val scheme = CouiTheme.colorScheme
    val pressInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .clip(CouiCapsuleShape)
            .background(if (selected) scheme.accent else scheme.container)
            .couiPressFeedback(pressInteraction, list = false)
            .semantics(mergeDescendants = true) {
                toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
            }
            .combinedClickable(
                interactionSource = pressInteraction,
                indication = null,
                role = Role.Checkbox,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            kind = CouiTextKind.ItemSummary,
            color = if (selected) scheme.onAccent else scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
