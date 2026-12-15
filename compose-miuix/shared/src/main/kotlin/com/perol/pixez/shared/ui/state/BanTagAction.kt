package com.perol.pixez.shared.ui.state

import com.perol.pixez.shared.data.model.IllustTag
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import io.github.aakira.napier.Napier

/**
 * 从作品详情屏蔽标签：写入屏蔽仓库后通知过滤刷新。
 * 普通失败交给调用方提示，取消继续传播；返回值表示是否实际完成写入和刷新。
 */
internal suspend fun BanRepository.insertBanTag(
    tag: IllustTag,
    settingsRepository: SettingsRepository,
    onFailure: (Throwable) -> Unit = {},
): Boolean {
    return suspendRunCatchingNonCancel {
        insertBanTag(tag.name, tag.translatedName.orEmpty())
        settingsRepository.notifyFilterChanged()
    }.fold(
        onSuccess = { true },
        onFailure = { error ->
            Napier.e("详情页屏蔽标签失败 tag=${tag.name}", error, tag = "BanTagAction")
            onFailure(error)
            false
        },
    )
}
