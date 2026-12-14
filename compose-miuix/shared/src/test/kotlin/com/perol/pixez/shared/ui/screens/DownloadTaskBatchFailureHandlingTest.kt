package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 下载任务页批量查询的错误边界守护。
 *
 * 批量查询失败时必须保留失败结果并展示错误反馈，不能把异常折叠成空列表后提示“没有任务”。
 * 两套皮肤共享同一业务语义，因此同时检查两份页面接线。
 */
class DownloadTaskBatchFailureHandlingTest {

    @Test
    fun `双皮肤批量下载任务查询失败不得降级为空列表`() {
        val sources = listOf(
            sourceOf("compose-miuix/shared/src/main/kotlin/com/perol/pixez/shared/ui/screens/DownloadTaskScreen.kt"),
            sourceOf("compose-miuix/shared/src/main/kotlin/com/perol/pixez/shared/ui/coui/page/CouiDownloadTaskScreen.kt"),
        )

        sources.forEach { source ->
            assertFalse(
                source.contains("getOrDefault(emptyList())"),
                "批量任务查询失败不得使用 getOrDefault(emptyList()) 静默变成空列表",
            )
            assertTrue(
                source.contains("retryFailedDownloads(") && source.contains("clearCompletedDownloads("),
                "批量任务查询必须显式处理查询异常",
            )
        }
    }

    private fun sourceOf(relativePath: String): String {
        var directory = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (directory.parentFile != null && !File(directory, "compose-miuix/shared/src").isDirectory) {
            directory = directory.parentFile ?: break
        }
        return File(directory, relativePath).readText()
    }
}
