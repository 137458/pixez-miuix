package com.perol.pixez.shared.ui.state

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 小说阅读器进度落库编排，由 MIUIX 与 COUI 共用。
 *
 * 恢复门闩关闭期间禁止回写，防止首帧 (0, 0) 覆盖历史位置。恢复后的自动保存仍做防抖；
 * 防抖期间离开页面由 [flush] 在独立后台作用域补写最新位置。所有实际写入由同一互斥锁
 * 串行化，并在落库前确认目标仍是最新观测；已开始且不响应取消的旧写入只能先完成，
 * 后续补写会再写入新位置，不能反过来被旧值覆盖。
 *
 * [record] 与 [flush] 由页面主线程调用；位置以 [kotlin.concurrent.Volatile] 发布给后台写入。
 */
internal class NovelReadingProgressWriter(
    private val novelId: Long,
    private val backgroundScope: CoroutineScope,
    private val saveProgress: suspend (novelId: Long, blockIndex: Int, blockOffset: Int) -> Unit,
) {
    private data class Position(val blockIndex: Int, val blockOffset: Int)

    private val writeMutex = Mutex()
    private var restored = false

    @kotlin.concurrent.Volatile
    private var latestPosition: Position? = null

    /** 本地进度读取完成（无论是否有旧记录）后放行回写。 */
    fun markRestored() {
        restored = true
    }

    /** 记录当前可见位置；恢复完成前忽略，不能将初始零位当作阅读进度。 */
    fun record(blockIndex: Int, blockOffset: Int) {
        if (restored) latestPosition = Position(blockIndex, blockOffset)
    }

    /**
     * 防抖到期后落库 [blockIndex] / [blockOffset]。
     * 若等待或写入期间已有更新的观测位置，则旧目标不再写入。
     */
    suspend fun persistDebounced(blockIndex: Int, blockOffset: Int) {
        if (!restored) return
        val target = Position(blockIndex, blockOffset)
        writeMutex.withLock {
            if (latestPosition == target) {
                saveProgress(novelId, target.blockIndex, target.blockOffset)
            }
        }
    }

    /**
     * 页面离场兜底：立即采用此刻列表中真实可见位置，并在独立作用域中等待写入归属。
     */
    fun flush(blockIndex: Int, blockOffset: Int) {
        if (!restored) return
        val target = Position(blockIndex, blockOffset)
        latestPosition = target
        backgroundScope.launch {
            try {
                writeMutex.withLock {
                    if (latestPosition == target) {
                        saveProgress(novelId, target.blockIndex, target.blockOffset)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.w("保存阅读进度失败 novelId=$novelId", e, tag = "NovelReadingProgress")
            }
        }
    }
}
