package com.perol.pixez.shared.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.perol.pixez.shared.data.model.SauceNaoResult
import com.perol.pixez.shared.data.repository.SauceNaoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * 搜索页 SauceNAO 以图搜图的共享状态。
 * 皮肤层只负责选择图片和渲染弹层，请求、重试、关闭与结果归属由本类维护。
 *
 * 同一时刻只接受最新一次上传：关闭或重新发起会取消旧请求，并递增 generation，
 * 即使旧网络调用不响应取消而迟到返回，也不能覆盖新搜索的状态。
 */
internal class SauceNaoSearchState(
    private val scope: CoroutineScope,
    private val repository: SauceNaoRepository,
) {
    val visibleState = mutableStateOf(false)
    val visible: Boolean get() = visibleState.value

    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<Throwable?>(null)
        private set
    var results by mutableStateOf<List<SauceNaoResult>>(emptyList())
        private set

    private var currentBytes: ByteArray? = null
    private var currentName: String? = null
    private var searchJob: Job? = null
    private var requestGeneration = 0L

    fun start(bytes: ByteArray, fileName: String?) {
        currentBytes = bytes
        currentName = fileName
        visibleState.value = true
        launchSearch(bytes, fileName)
    }

    fun retry() {
        val bytes = currentBytes ?: return
        visibleState.value = true
        launchSearch(bytes, currentName)
    }

    fun dismiss() {
        visibleState.value = false
        requestGeneration++
        searchJob?.cancel()
        searchJob = null
        isLoading = false
    }

    private fun launchSearch(bytes: ByteArray, fileName: String?) {
        val generation = ++requestGeneration
        searchJob?.cancel()
        isLoading = true
        error = null
        results = emptyList()
        searchJob = scope.launch {
            try {
                val found = repository.search(bytes, fileName)
                if (generation == requestGeneration) {
                    results = found
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration) {
                    error = e
                }
            } finally {
                if (generation == requestGeneration) {
                    isLoading = false
                }
            }
        }
    }
}

/**
 * 为搜索页创建与 Compose 生命周期绑定的 SauceNAO 状态。
 * 弹层库直接写回 visible=false（手势关闭等）时也收口到 [SauceNaoSearchState.dismiss]，取消在途上传。
 */
@Composable
internal fun rememberSauceNaoSearchState(repository: SauceNaoRepository): SauceNaoSearchState {
    val scope = rememberCoroutineScope()
    val state = remember(scope, repository) { SauceNaoSearchState(scope, repository) }
    LaunchedEffect(state) {
        snapshotFlow { state.visibleState.value }.drop(1).collect { visible ->
            if (!visible && state.isLoading) state.dismiss()
        }
    }
    return state
}
