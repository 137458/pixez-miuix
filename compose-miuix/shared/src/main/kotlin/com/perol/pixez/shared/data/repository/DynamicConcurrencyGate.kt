package com.perol.pixez.shared.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * 实例级动态并发门控：所有下载任务共享 [limitProvider] 给出的并发上限。
 *
 * 等待者通过广播版本号重新检查许可，而不是一对一移交可消费的令牌：任何等待者被取消都不会吞掉其他任务的机会。
 * [capacityVersion] 变化时也会唤醒等待者，使调高上限后排队任务立即继续。
 */
internal class DynamicConcurrencyGate(
    private val limitProvider: () -> Int,
    private val capacityVersion: StateFlow<Int> = MutableStateFlow(0),
) {
    /** 仅保护同步的计数读写；临界区不挂起，取消不会在归还许可的中途生效。 */
    private val lock = Any()
    private var activeCount = 0
    private val releaseVersion = MutableStateFlow(0L)

    suspend fun <T> withPermit(block: suspend () -> T): T {
        acquire()
        return try {
            block()
        } finally {
            synchronized(lock) {
                if (activeCount > 0) activeCount--
            }
            releaseVersion.update { it + 1 }
        }
    }

    private suspend fun acquire() {
        while (true) {
            currentCoroutineContext().ensureActive()
            val observedRelease = releaseVersion.value
            val observedCapacity = capacityVersion.value
            // 上限来源由调用方提供，不在计数锁内执行其可能阻塞或抛异常的逻辑。
            val limit = limitProvider().coerceAtLeast(1)
            val acquired = synchronized(lock) {
                if (activeCount < limit) {
                    activeCount++
                    true
                } else {
                    false
                }
            }
            if (acquired) return
            // 先记录版本再查许可，避免检查与挂起之间漏掉释放或上限变化。
            combine(releaseVersion, capacityVersion) { release, capacity -> release to capacity }
                .first { (release, capacity) ->
                    release != observedRelease || capacity != observedCapacity
                }
        }
    }
}
