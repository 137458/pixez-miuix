package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.isLoggedIn
import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.data.repository.UserRepository
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

/** AI 显示偏好初次读取的结果；未登录时选项保持隐藏，读取失败必须与未登录区分。 */
internal sealed interface ShieldAiPreferenceLoad {
    data object NotLoggedIn : ShieldAiPreferenceLoad
    data class Loaded(val showAI: Boolean) : ShieldAiPreferenceLoad
    data class Failed(val error: Throwable) : ShieldAiPreferenceLoad
}

internal suspend fun loadShieldAiPreference(
    accountRepository: AccountRepository,
    userRepository: UserRepository,
): ShieldAiPreferenceLoad =
    try {
        val account = accountRepository.currentAccount()
        if (account?.isLoggedIn != true) {
            ShieldAiPreferenceLoad.NotLoggedIn
        } else {
            ShieldAiPreferenceLoad.Loaded(userRepository.getUserAISettings().showAI)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Napier.e("加载 AI 显示设置失败", error, tag = "ShieldAiPreference")
        ShieldAiPreferenceLoad.Failed(error)
    }
