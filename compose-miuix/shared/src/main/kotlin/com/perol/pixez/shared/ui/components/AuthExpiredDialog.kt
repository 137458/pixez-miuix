package com.perol.pixez.shared.ui.components

import androidx.compose.runtime.Composable
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.glass.GlassDialog

/**
 * 登录凭证失效提示：账号行仍在但 token 已被清理/吊销时，由 UI 根层统一弹出。
 *
 * 「重新登录」跳转账号管理页；「稍后」仅关闭本次提示，后续请求再次失败会重新提示。
 */
@Composable
fun AuthExpiredDialog(
    show: Boolean,
    onRelogin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    // 挂在 RootContent 根 Scaffold 宿主内：通过 GlassDialog 渲染在所有页面之上，
    // 采样根级 LocalBackdrop（支持时开启毛玻璃，不支持或不可用时自动降级实色）。
    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = LocalBackdrop.current,
        title = strings.dialogAuthExpiredTitle,
        summary = strings.dialogAuthExpiredSummary,
    ) {
        GlassDialogDualButtons(
            secondaryText = strings.btnLater,
            onSecondaryClick = onDismiss,
            primaryText = strings.btnRelogin,
            onPrimaryClick = onRelogin,
        )
    }
}
