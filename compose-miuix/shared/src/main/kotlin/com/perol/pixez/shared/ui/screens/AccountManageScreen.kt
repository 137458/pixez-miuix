package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.LocalAccountRepository
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.ConfirmDialog
import com.perol.pixez.shared.ui.components.DelayedClearEffect
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.actionFailureToast
import com.perol.pixez.shared.ui.state.runAccountManageAction
import com.perol.pixez.shared.ui.components.PixivAsyncImage
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.i18n.LocalStrings
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 多账号管理界面。
 *
 * 遵循 Xiaomi HyperOS / MIUIX 规范，支持查看所有已登录账号、一键切换当前活跃账号、移除指定账号以及添加新账号。
 */
@Composable
fun AccountManageScreen(
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
) {
    // 中-9：数据仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val accountRepository = LocalAccountRepository.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var accounts by remember { mutableStateOf<List<AccountPersist>>(emptyList()) }
    var currentAccount by remember { mutableStateOf<AccountPersist?>(null) }
    var accountToDelete by remember { mutableStateOf<AccountPersist?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val toastSink = LocalToastSink.current

    // 弹窗关闭后延迟清理引用，保证退场动画期间数据完整并不泄漏引用
    DelayedClearEffect(showDeleteDialog, accountToDelete) {
        accountToDelete = null
    }

    fun refreshAccounts() {
        scope.launch {
            runAccountManageAction(
                logLabel = "读取账号列表失败",
                onFailure = { error ->
                    toastSink(actionFailureToast(strings.accountManageTitle, error, strings))
                },
            ) {
                val latestAccounts = accountRepository.getAllAccounts()
                val latestCurrent = accountRepository.currentAccount()
                accounts = latestAccounts
                currentAccount = latestCurrent
            }
        }
    }

    fun performSwitchAccount(userId: String) {
        scope.launch {
            val switched = runAccountManageAction(
                logLabel = "切换账号失败",
                onFailure = { error ->
                    toastSink(actionFailureToast(strings.accountSwitch, error, strings))
                },
            ) {
                accountRepository.switchAccount(userId)
            }
            if (switched) {
                refreshAccounts()
                toastSink(ToastData(strings.accountSwitchSuccess, ToastType.Success))
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshAccounts()
    }

    val backdrop = rememberBlurBackdrop()
    val scrollBehavior = MiuixScrollBehavior()

    BlurTopBarScaffold(
        title = strings.accountManageTitle,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
        actions = {
            GlassIconButton(onClick = onAddAccount) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                    contentDescription = strings.accountAdd,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .blurBackdropSource(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                contentPadding = innerPadding,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Spacer(modifier = Modifier.height(6.dp)) }

                if (accounts.isEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = strings.accountEmpty,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = onAddAccount) {
                                    Text(strings.accountAdd)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            accounts.forEach { account ->
                                val isActive = account.userId == currentAccount?.userId
                                BasicComponent(
                                    title = account.name,
                                    summary = "@${account.account} (${account.userId})",
                                    startAction = {
                                        // 用户头像
                                        PixivAsyncImage(
                                            model = account.userImage,
                                            contentDescription = account.name,
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(CircleShape),
                                        )
                                    },
                                    onClick = {
                                        if (!isActive) {
                                            performSwitchAccount(account.userId)
                                        }
                                    },
                                    endActions = {
                                        // 操作按钮区
                                        if (isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.15f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = strings.accountCurrentActive,
                                                    style = MiuixTheme.textStyles.footnote2.copy(fontWeight = FontWeight.Medium),
                                                    color = MiuixTheme.colorScheme.primary,
                                                )
                                            }
                                        } else {
                                            Button(
                                                onClick = {
                                                    performSwitchAccount(account.userId)
                                                },
                                                modifier = Modifier.height(32.dp),
                                            ) {
                                                Text(
                                                    text = strings.accountSwitch,
                                                    style = MiuixTheme.textStyles.footnote1,
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(6.dp))

                                        // 移除账号按钮
                                        IconButton(
                                            onClick = {
                                                accountToDelete = account
                                                showDeleteDialog = true
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                                contentDescription = strings.accountDelete,
                                                tint = MiuixTheme.colorScheme.error.copy(alpha = 0.8f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = onAddAccount,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            contentColor = MiuixTheme.colorScheme.primary,
                        ),
                    ) {
                        Text(
                            text = "+ ${strings.accountAdd}",
                            style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }

            // 移除账号确认弹窗
            val deleteTarget = accountToDelete
            ConfirmDialog(
                show = showDeleteDialog && deleteTarget != null,
                title = strings.accountDeleteConfirmTitle,
                summary = deleteTarget?.let { "${strings.accountDeleteConfirmMsg}\n(${it.name} - @${it.account})" }
                    ?: strings.accountDeleteConfirmMsg,
                confirmText = strings.confirm,
                destructive = true,
                onDismiss = { showDeleteDialog = false },
                onConfirm = {
                    val targetId = deleteTarget?.userId
                    showDeleteDialog = false
                    if (targetId != null) {
                        scope.launch {
                            val deleted = runAccountManageAction(
                                logLabel = "移除账号失败",
                                onFailure = { error ->
                                    toastSink(actionFailureToast(strings.accountDelete, error, strings))
                                },
                            ) {
                                accountRepository.deleteAccount(targetId)
                            }
                            if (deleted) refreshAccounts()
                        }
                    }
                },
            )

        }
    }
}
