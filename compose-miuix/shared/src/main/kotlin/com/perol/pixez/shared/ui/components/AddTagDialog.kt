package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField

/**
 * 添加标签弹窗：单个输入框 + 取消/添加按钮，供收藏标签与屏蔽标签页面复用。
 *
 * @param show 是否展示。
 * @param title 标题。
 * @param summary 摘要。
 * @param isLoading 提交中：按钮显示「添加中」并禁用。
 * @param onDismiss 关闭回调。
 * @param onConfirm 确认回调，入参为去掉首尾空白后的标签名。
 */
@Composable
fun AddTagDialog(
    show: Boolean,
    title: String,
    summary: String,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val strings = LocalStrings.current
    val name = remember { TextFieldState() }
    LaunchedEffect(show) {
        if (show) name.clearText()
    }

    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = LocalBackdrop.current,
        title = title,
        summary = summary,
    ) {
        GlassTextField(
            state = name,
            label = strings.tags,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        GlassDialogDualButtons(
            secondaryText = strings.cancel,
            onSecondaryClick = onDismiss,
            primaryText = if (isLoading) strings.btnAdding else strings.btnAdd,
            onPrimaryClick = {
                val trimmed = name.text.toString().trim()
                if (trimmed.isNotBlank()) {
                    onConfirm(trimmed)
                }
            },
            primaryEnabled = !isLoading,
        )
    }
}
