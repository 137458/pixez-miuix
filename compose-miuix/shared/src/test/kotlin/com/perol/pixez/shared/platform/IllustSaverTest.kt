package com.perol.pixez.shared.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class IllustSaverTest {
    @Test
    fun `相同目标的并发保存按顺序完成`() = runTest {
        val events = mutableListOf<String>()
        val firstEntered = CompletableDeferred<Unit>()
        val finishFirst = CompletableDeferred<Unit>()

        val first = launch {
            MediaStoreSaveCoordinator.withLock("images", "Pictures/PixEz", "same.jpg") {
                events += "first-entered"
                firstEntered.complete(Unit)
                finishFirst.await()
                events += "first-finished"
            }
        }
        firstEntered.await()

        val second = launch {
            MediaStoreSaveCoordinator.withLock("images", "Pictures/PixEz", "same.jpg") {
                events += "second-entered"
            }
        }
        runCurrent()
        assertEquals(listOf("first-entered"), events)

        finishFirst.complete(Unit)
        first.join()
        second.join()

        assertEquals(listOf("first-entered", "first-finished", "second-entered"), events)
    }

    @Test
    fun `未更新任何 MediaStore 行时发布失败`() {
        assertFailsWith<IllegalStateException> {
            requireMediaStorePublish(updatedRows = 0, displayErrorName = "same.jpg")
        }
    }

    @Test
    fun `成功更新 MediaStore 行时允许发布`() {
        requireMediaStorePublish(updatedRows = 1, displayErrorName = "same.jpg")
        requireMediaStorePublish(updatedRows = 2, displayErrorName = "archive.zip")
    }
}
