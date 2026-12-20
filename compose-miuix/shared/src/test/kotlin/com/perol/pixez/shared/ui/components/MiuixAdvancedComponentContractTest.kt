package com.perol.pixez.shared.ui.components

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MiuixAdvancedComponentContractTest {

    @Test
    fun `scrollable liquid filters use caller stable keys and standard scroll handling`() {
        val source = locateSharedSourceFile("ui/components/LiquidFilterBar.kt").readText()

        assertTrue(source.contains("itemKey: ((T) -> Any)? = null"), "滚动筛选项应允许调用方提供稳定唯一 key")
        assertTrue(source.contains("key = { index -> itemKey?.invoke(items[index]) ?: (items[index] as? Any) ?: index }"), "应优先使用业务 key 或条目值，空值时回退到位置 key")
        assertFalse(source.contains("it.hashCode()"), "哈希值不能作为 LazyRow 的唯一 key")
        assertFalse(source.contains("dispatchRawDelta"), "筛选栏不应绕过 Compose 滚动状态管线")
        assertFalse(source.contains("scrollDelta.y * 64f"), "滚轮增量不是跨平台像素值，不能固定缩放")
    }

    @Test
    fun `liquid filter chips expose selected semantics`() {
        val source = locateSharedSourceFile("ui/components/LiquidFilterBar.kt").readText()

        assertTrue(source.contains(".selectable("), "筛选芯片应向辅助技术暴露选中状态")
        assertTrue(source.contains("selected = selected"), "筛选芯片语义必须随所选状态更新")
    }

    @Test
    fun `MIUIX tag dialog uses the state based text field API`() {
        val source = locateSharedSourceFile("ui/components/AddTagDialog.kt").readText()

        assertTrue(
            source.contains("TextField(") && source.contains("state = name"),
            "标签弹窗应使用当前 MIUIX TextFieldState API",
        )
        assertFalse(source.contains("value = name"), "标签弹窗不得继续调用已弃用的值回调重载")
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
