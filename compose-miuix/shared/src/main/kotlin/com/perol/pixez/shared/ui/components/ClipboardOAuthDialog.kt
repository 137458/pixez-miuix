package com.perol.pixez.shared.ui.components

import androidx.compose.runtime.Composable
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.glass.GlassDialog

/**
 * 剪贴板 OAuth 登录二次确认弹窗：
 * 防止剪贴板中残留或被其它应用写入的 Pixiv OAuth 回调链接在用户无感知情况下静默兑换登录。
 */
@Composable
fun ClipboardOAuthDialog(
    show: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = LocalBackdrop.current,
        title = strings.dialogClipboardOAuthTitle,
        summary = strings.dialogClipboardOAuthSummary,
    ) {
        GlassDialogDualButtons(
            secondaryText = strings.cancel,
            onSecondaryClick = onDismiss,
            primaryText = strings.btnContinueLogin,
            onPrimaryClick = onConfirm,
        )
    }
}
