package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier

internal suspend fun logoutAccount(
    accountRepository: AccountRepository,
    onLoggedOut: () -> Unit,
    onFailure: (Throwable) -> Unit = {},
): Boolean = suspendRunCatchingNonCancel { accountRepository.logout() }.fold(
    onSuccess = { onLoggedOut(); true },
    onFailure = { error ->
        Napier.e("退出登录失败", error, tag = "AccountLogoutAction")
        onFailure(error)
        false
    },
)
