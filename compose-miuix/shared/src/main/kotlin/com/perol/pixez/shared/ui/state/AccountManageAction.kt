package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier

internal suspend fun runAccountManageAction(
    logLabel: String,
    onFailure: (Throwable) -> Unit = {},
    action: suspend () -> Unit,
): Boolean = suspendRunCatchingNonCancel { action() }.fold(
    onSuccess = { true },
    onFailure = { error ->
        Napier.e(logLabel, error, tag = "AccountManageAction")
        onFailure(error)
        false
    },
)
