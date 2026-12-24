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

    @Test
    fun `发布因旧同名记录被系统自动加后缀时在删旧后恢复目标文件名`() {
        val events = mutableListOf<String>()
        publishAndDeduplicateMediaStoreRecord(
            targetFileName = "same.jpg",
            displayErrorName = "same.jpg",
            publish = {
                events += "publish"
                1
            },
            deletePrevious = { events += "delete-old" },
            queryDisplayName = {
                events += "query"
                "same (1).jpg"
            },
            renameToTarget = { events += "rename-back" },
        )

        assertEquals(listOf("publish", "delete-old", "query", "rename-back"), events)
    }

    @Test
    fun `发布后文件名已匹配目标时不执行冗余重命名`() {
        val events = mutableListOf<String>()
        publishAndDeduplicateMediaStoreRecord(
            targetFileName = "same.jpg",
            displayErrorName = "same.jpg",
            publish = {
                events += "publish"
                1
            },
            deletePrevious = { events += "delete-old" },
            queryDisplayName = {
                events += "query"
                "same.jpg"
            },
            renameToTarget = { events += "rename-back" },
        )

        assertEquals(listOf("publish", "delete-old", "query"), events)
    }

    @Test
    fun `发布更新 0 行失败时不删除既有同名记录`() {
        val events = mutableListOf<String>()
        assertFailsWith<IllegalStateException> {
            publishAndDeduplicateMediaStoreRecord(
                targetFileName = "same.jpg",
                displayErrorName = "same.jpg",
                publish = {
                    events += "publish"
                    0
                },
                deletePrevious = { events += "delete-old" },
                queryDisplayName = {
                    events += "query"
                    "same (1).jpg"
                },
                renameToTarget = { events += "rename-back" },
            )
        }

        assertEquals(listOf("publish"), events)
    }
}
