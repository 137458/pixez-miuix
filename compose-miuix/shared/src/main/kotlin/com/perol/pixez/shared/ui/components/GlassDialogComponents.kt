package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 玻璃弹窗动作按钮描述（供横排双按钮顺序与角色解析）。 */
internal data class GlassDialogButtonSpec(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
)

/**
 * 解析玻璃弹窗双按钮的左右顺序与语义角色。
 */
internal fun resolveDualDialogButtonSpecs(
    secondaryText: String,
    onSecondaryClick: () -> Unit,
    primaryText: String,
    onPrimaryClick: () -> Unit,
    secondaryEnabled: Boolean = true,
    primaryEnabled: Boolean = true,
    primaryRole: GlassDialogButtonRole = GlassDialogButtonRole.Primary,
    primaryFirst: Boolean = false,
): Pair<GlassDialogButtonSpec, GlassDialogButtonSpec> {
    val secondary = GlassDialogButtonSpec(
        text = secondaryText,
        onClick = onSecondaryClick,
        enabled = secondaryEnabled,
        role = GlassDialogButtonRole.Normal,
    )
    val primary = GlassDialogButtonSpec(
        text = primaryText,
        onClick = onPrimaryClick,
        enabled = primaryEnabled,
        role = primaryRole,
    )
    return if (primaryFirst) primary to secondary else secondary to primary
}

/** 玻璃弹窗单个动作按钮：保持 GlassDialogButton 默认高度与圆角，兼顾长文案双行居中不截断。 */
@Composable
internal fun GlassDialogActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
    insideMargin: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
) {
    GlassDialogButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        role = role,
        cornerRadius = GlassDialogButtonDefaults.CornerRadius,
        minWidth = GlassDialogButtonDefaults.MinWidth,
        minHeight = GlassDialogButtonDefaults.MinHeight,
        insideMargin = insideMargin,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.button,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 玻璃弹窗标准横向双按钮栏：左次要/取消，右主要/危险（支持按 [primaryFirst] 调换）。 */
@Composable
internal fun GlassDialogDualButtons(
    secondaryText: String,
    onSecondaryClick: () -> Unit,
    primaryText: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryEnabled: Boolean = true,
    primaryEnabled: Boolean = true,
    primaryRole: GlassDialogButtonRole = GlassDialogButtonRole.Primary,
    primaryFirst: Boolean = false,
) {
    val (left, right) = resolveDualDialogButtonSpecs(
        secondaryText = secondaryText,
        onSecondaryClick = onSecondaryClick,
        primaryText = primaryText,
        onPrimaryClick = onPrimaryClick,
        secondaryEnabled = secondaryEnabled,
        primaryEnabled = primaryEnabled,
        primaryRole = primaryRole,
        primaryFirst = primaryFirst,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassDialogActionButton(
            text = left.text,
            onClick = left.onClick,
            enabled = left.enabled,
            role = left.role,
            modifier = Modifier.weight(1f),
        )
        GlassDialogActionButton(
            text = right.text,
            onClick = right.onClick,
            enabled = right.enabled,
            role = right.role,
            modifier = Modifier.weight(1f),
        )
    }
}
