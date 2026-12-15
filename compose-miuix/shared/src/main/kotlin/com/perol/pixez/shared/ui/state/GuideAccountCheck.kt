package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.AccountPersist
import com.perol.pixez.shared.data.repository.AccountRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

internal sealed interface GuideAccountCheck {
    data object Checking : GuideAccountCheck
    data class Loaded(val account: AccountPersist?) : GuideAccountCheck
    data class Failed(val error: Throwable) : GuideAccountCheck
}

internal suspend fun checkGuideAccount(accountRepository: AccountRepository): GuideAccountCheck =
    try {
        GuideAccountCheck.Loaded(accountRepository.currentAccount())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Napier.e("引导页检测账号状态失败", error, tag = "GuideAccountCheck")
        GuideAccountCheck.Failed(error)
    }
