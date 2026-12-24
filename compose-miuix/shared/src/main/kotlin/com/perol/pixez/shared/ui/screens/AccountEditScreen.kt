package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.PixivApiErrorFormatter
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.platform.IllustClipboard
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.runClipboardShare
import com.perol.pixez.shared.ui.components.actionFailureMessage
import com.perol.pixez.shared.ui.state.rememberAccountSession
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.launch
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import com.perol.pixez.shared.ui.i18n.LocalStrings



/**
 * 简单邮箱格式校验正则，用于保存前的基础格式检查。
 */
internal val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

/**
 * 账号信息编辑页。
 *
 * 支持查看当前账号、修改邮箱与密码、复制 Refresh Token、跳转账号注销页面。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun AccountEditScreen(
    onBack: () -> Unit,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val accountRepository = LocalAccountRepository.current
    val accountSession = rememberAccountSession()
    val coroutineScope = rememberCoroutineScope()
    val clipboard = remember { IllustClipboard() }

    // Form state is scoped to the account that supplied its initial values.
    var account by remember(accountSession.user?.userId, accountSession.isLoggedIn) {
        mutableStateOf<AccountPersist?>(null)
    }

    // 表单输入状态：当前密码、新密码、邮箱。
    // 密码使用 remember 而非 rememberSaveable，避免明文密码进入 Saved Instance State。
    var currentPassword by remember(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf("") }
    var newPassword by remember(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf("") }
    // 邮箱使用 remember 而非 rememberTextFieldState：邮箱属于账号敏感信息，不写入 Saved Instance State；
    // 配置变更后页面会重新加载当前账号并回填邮箱，避免信息泄露。
    val emailState = remember(accountSession.user?.userId, accountSession.isLoggedIn) { TextFieldState() }

    // 密码框显示/隐藏切换状态。
    var currentPasswordVisible by rememberSaveable(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf(false) }
    var newPasswordVisible by rememberSaveable(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf(false) }

    // 操作中的 loading 状态。
    var isSaving by remember(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf(false) }

    // 是否显示注销确认对话框。
    var showDeletionConfirm by remember(accountSession.user?.userId, accountSession.isLoggedIn) { mutableStateOf(false) }

    // 统一的全局 Toast 通道。
    val toastSink = LocalToastSink.current

    val strings = LocalStrings.current

    // 每次账号身份变化都重新加载邮箱，并立即以 keyed state 清掉旧账号表单和密码。
    LaunchedEffect(accountRepository, accountSession.user?.userId, accountSession.isLoggedIn) {
        val expectedUserId = accountSession.user?.userId
        if (expectedUserId == null || accountSession.isLoggedIn != true) return@LaunchedEffect

        suspendRunCatchingNonCancel {
            accountRepository.currentAccount()
        }
            .onSuccess { active ->
                if (active?.userId == expectedUserId) {
                    account = active
                    emailState.setTextAndPlaceCursorAtEnd(active.mailAddress.orEmpty())
                }
            }
            .onFailure { e ->
                Napier.e("加载账号信息失败", e)
                toastSink(ToastData(PixivApiErrorFormatter.format(e, strings), ToastType.Error))
            }
    }

    val scrollBehavior = top.yukonga.miuix.kmp.basic.MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.accountEditTitle,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                contentPadding = paddingValues,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
            ) {
                item {
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        AccountInfoSection(
                            account = account,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                item {
                    SmallTitle(text = strings.accountEditSectionInfo)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextField(
                                value = currentPassword,
                                onValueChange = { currentPassword = it },
                                label = strings.accountEditCurrentPassword,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                visualTransformation = if (currentPasswordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    PasswordVisibilityToggle(
                                        visible = currentPasswordVisible,
                                        onToggle = { currentPasswordVisible = !currentPasswordVisible },
                                    )
                                },
                            )
                            TextField(
                                value = newPassword,
                                onValueChange = { newPassword = it },
                                label = strings.accountEditNewPassword,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                visualTransformation = if (newPasswordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    PasswordVisibilityToggle(
                                        visible = newPasswordVisible,
                                        onToggle = { newPasswordVisible = !newPasswordVisible },
                                    )
                                },
                            )
                            TextField(
                                state = emailState,
                                label = strings.accountEditEmail,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    if (isSaving) return@Button
                                    val formAccount = account ?: return@Button
                                    val email = emailState.text.toString()
                                    if (currentPassword.isBlank()) {
                                        toastSink(ToastData(strings.accountEditInputCurrentPassword, ToastType.Error))
                                        return@Button
                                    }
                                    if (email.isBlank()) {
                                        toastSink(ToastData(strings.accountEditInputEmail, ToastType.Error))
                                        return@Button
                                    }
                                    if (!EMAIL_REGEX.matches(email)) {
                                        toastSink(ToastData(strings.accountEditEmailFormatError, ToastType.Error))
                                        return@Button
                                    }

                                    coroutineScope.launch {
                                        try {
                                            isSaving = true
                                            suspendRunCatchingNonCancel {
                                                accountRepository.editAccount(
                                                    currentPassword = currentPassword,
                                                    newPassword = newPassword.takeIf { it.isNotBlank() },
                                                    newMailAddress = email.takeIf { it.isNotBlank() },
                                                    expectedUserId = formAccount.userId,
                                                )
                                            }.onSuccess {
                                                toastSink(ToastData(strings.accountEditSaveSuccess, ToastType.Success))
                                                currentPassword = ""
                                                newPassword = ""
                                            }.onFailure { e ->
                                                toastSink(ToastData(actionFailureMessage(strings.accountEditSaveFailed, e, strings), ToastType.Error))
                                                Napier.e("保存账号信息失败", e)
                                            }
                                        } finally {
                                            isSaving = false
                                        }
                                    }
                                },
                                enabled = !isSaving && account != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = if (isSaving) strings.accountEditSaving else strings.accountEditSave)
                            }
                        }
                    }
                }

                // 仅已邮箱认证账号展示 Refresh Token 复制入口。
                if (account?.isMailAuthorized == 1) {
                    item {
                        SmallTitle(text = strings.accountEditSectionSecurity)
                        top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            BasicComponent(
                                title = strings.accountEditCopyRefreshToken,
                                summary = strings.accountEditCopyRefreshTokenSummary,
                                onClick = {
                                    account?.refreshToken?.let { token ->
                                        runClipboardShare(
                                            success = ToastData(strings.copiedToClipboard, ToastType.Success),
                                            failurePrefix = "${strings.copy}${strings.failedSuffix}",
                                            onToast = toastSink,
                                        ) { clipboard.copy(token) }.onFailure { e ->
                                            Napier.e("复制 refresh token 失败", e)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = strings.accountEditSectionDanger)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        BasicComponent(
                            title = strings.accountEditLogoutTitle,
                            summary = strings.accountEditLogoutSummary,
                            onClick = { showDeletionConfirm = true },
                        )
                    }
                }
            }

            // 账号注销二次确认：确认后使用系统浏览器打开注销页。
            GlassDialog(
                show = showDeletionConfirm,
                onDismissRequest = { showDeletionConfirm = false },
                backdrop = LocalBackdrop.current,
                title = strings.accountEditLogoutTitle,
                summary = strings.accountEditLogoutConfirm,
            ) {
                GlassDialogDualButtons(
                    secondaryText = strings.cancel,
                    onSecondaryClick = { showDeletionConfirm = false },
                    primaryText = strings.confirm,
                    onPrimaryClick = {
                        showDeletionConfirm = false
                        openSafeUrl(AppConstants.Urls.PIXIV_LEAVE_ACCOUNT, strings, onError = { message ->
                            toastSink(ToastData(message, ToastType.Error))
                        })
                    },
                    primaryRole = GlassDialogButtonRole.Destructive,
                )
            }
        }
    }
}

/**
 * 账号信息只读展示：账号名与 Pixiv ID。
 */
@Composable
private fun AccountInfoSection(
    account: AccountPersist?,
    modifier: Modifier = Modifier,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = account?.name ?: "",
            style = MiuixTheme.textStyles.title3,
        )
        val accountText = account?.account ?: ""
        val accountState = remember(accountText) { TextFieldState(accountText) }
        TextField(
            state = accountState,
            label = strings.pixivId,
            modifier = Modifier.fillMaxWidth(),
            enabled = false,
            readOnly = true,
        )
    }
}

/**
 * 密码可见性切换按钮。
 */
@Composable
private fun PasswordVisibilityToggle(
    visible: Boolean,
    onToggle: () -> Unit,
) {
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    IconButton(onClick = onToggle) {
        Icon(
            painter = rememberSymbolPainter(if (visible) MiuixIcons.Symbol.Hide else MiuixIcons.Symbol.Show),
            contentDescription = if (visible) strings.accountEditHidePassword else strings.accountEditShowPassword,
        )
    }
}
