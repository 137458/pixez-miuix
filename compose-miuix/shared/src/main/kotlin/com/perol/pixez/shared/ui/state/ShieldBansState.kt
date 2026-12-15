package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.perol.pixez.shared.data.repository.BanRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 屏蔽设置页的三张列表与加载状态，由 MIUIX 与 COUI 共用。
 *
 * 每次刷新取得新的代次并取消前一次读取。即使旧查询不能及时响应取消，
 * 其快照也不能覆盖增删后发起的更新读取；失败或取消都不能把加载态留给下一次刷新。
 */
internal class ShieldBansState(
    private val scope: CoroutineScope,
    private val banRepository: BanRepository,
    private val onError: (Throwable) -> Unit,
) {
    var banTags by mutableStateOf<List<BanRepository.BanTag>>(emptyList())
        private set
    var banUsers by mutableStateOf<List<BanRepository.BanUser>>(emptyList())
        private set
    var banIllusts by mutableStateOf<List<BanRepository.BanIllust>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set

    private var loadJob: Job? = null
    private var loadGeneration = 0L

    fun refresh() {
        val generation = ++loadGeneration
        loadJob?.cancel()
        loadJob = scope.launch {
            isLoading = true
            try {
                val tags = banRepository.getAllBanTags()
                val users = banRepository.getAllBanUsers()
                val illusts = banRepository.getAllBanIllusts()
                if (generation == loadGeneration) {
                    banTags = tags.sortedBy { it.name.lowercase() }
                    banUsers = users.sortedBy { it.name.lowercase() }
                    banIllusts = illusts.sortedBy { it.name.lowercase() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == loadGeneration) {
                    onError(e)
                }
            } finally {
                if (generation == loadGeneration) {
                    isLoading = false
                }
            }
        }
    }
}

/** 创建与当前组合生命周期绑定、首次进入即读取的屏蔽列表状态。 */
@Composable
internal fun rememberShieldBansState(
    banRepository: BanRepository,
    onError: (Throwable) -> Unit,
): ShieldBansState {
    val scope = rememberCoroutineScope()
    val latestOnError = rememberUpdatedState(onError)
    val state = remember(scope, banRepository) {
        ShieldBansState(scope, banRepository) { error -> latestOnError.value(error) }
    }
    LaunchedEffect(state) { state.refresh() }
    return state
}
