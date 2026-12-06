package com.perol.pixez.shared.platform

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 保存方式归一、SAF 相对路径解析与 tree URI 展示的纯逻辑用例。 */
class SaveModePolicyTest {

    // ---------- saveMode 分支选择 ----------

    @Test
    fun `saveMode 0 走 MediaStore`() {
        assertEquals(SaveMode.MEDIA_STORE, SaveMode.fromStorageValue(0))
    }

    @Test
    fun `saveMode 1 走 SAF`() {
        assertEquals(SaveMode.SAF, SaveMode.fromStorageValue(1))
    }

    @Test
    fun `历史值 2 与未知值一律回落 MediaStore`() {
        assertEquals(SaveMode.MEDIA_STORE, SaveMode.fromStorageValue(2))
        assertEquals(SaveMode.MEDIA_STORE, SaveMode.fromStorageValue(-1))
        assertEquals(SaveMode.MEDIA_STORE, SaveMode.fromStorageValue(Int.MAX_VALUE))
    }

    @Test
    fun `枚举序号与存储值一一对应`() {
        // 设置页用 ordinal 作为下拉选中项索引，顺序错位会让 UI 选错分支。
        assertEquals(SaveMode.STORAGE_MEDIA_STORE, SaveMode.MEDIA_STORE.ordinal)
        assertEquals(SaveMode.STORAGE_SAF, SaveMode.SAF.ordinal)
    }

    // ---------- SAF 子目录路径解析 ----------

    @Test
    fun `无子目录时只有文件名一段`() {
        assertEquals(listOf("123456_p0.jpg"), SafPathPolicy.relativeSegments("123456_p0.jpg"))
    }

    @Test
    fun `子目录与文件名中的斜杠都展开为多级目录`() {
        assertEquals(
            listOf("NSFW", "Artist_1", "sub", "deep", "1.jpg"),
            SafPathPolicy.relativeSegments("sub/deep/1.jpg", subDir = "NSFW/Artist_1"),
        )
    }

    @Test
    fun `空段被丢弃且子目录非法字符被清洗`() {
        assertEquals(
            listOf("a", "b_c", "1.jpg"),
            SafPathPolicy.relativeSegments("  //1.jpg  ", subDir = " a/b:c "),
        )
    }

    @Test
    fun `路径遍历片段必须失败而不是静默改名`() {
        assertFailsWith<IllegalArgumentException> { SafPathPolicy.relativeSegments("../evil.png") }
        assertFailsWith<IllegalArgumentException> { SafPathPolicy.relativeSegments("a/../evil.png") }
        assertFailsWith<IllegalArgumentException> { SafPathPolicy.relativeSegments(".") }
    }

    @Test
    fun `空文件名必须失败`() {
        assertFailsWith<IllegalArgumentException> { SafPathPolicy.relativeSegments("   ") }
        assertFailsWith<IllegalArgumentException> { SafPathPolicy.relativeSegments(" / ") }
    }

    // ---------- MIME 口径 ----------

    @Test
    fun `zip 与常见图片扩展名映射到既有 MIME`() {
        assertEquals("application/zip", SaveMimeTypes.of("1_ugoira.zip"))
        assertEquals("image/png", SaveMimeTypes.of("a.PNG"))
        assertEquals("image/gif", SaveMimeTypes.of("a.gif"))
        assertEquals("image/webp", SaveMimeTypes.of("a.webp"))
        assertEquals("image/jpeg", SaveMimeTypes.of("a.jpg"))
        assertEquals("image/jpeg", SaveMimeTypes.of("a.unknown"))
    }

    // ---------- tree URI 展示 ----------

    @Test
    fun `primary 文档 ID 展示为可读目录`() {
        assertEquals(
            "Pictures/PixEz",
            SafTreeUriDisplay.label(
                "content://com.android.externalstorage.documents/tree/primary%3APictures%2FPixEz",
            ),
        )
    }

    @Test
    fun `带 document 段的 URI 只取 tree 段`() {
        assertEquals(
            "Pictures/PixEz",
            SafTreeUriDisplay.label(
                "content://com.android.externalstorage.documents/tree/primary%3APictures%2FPixEz" +
                    "/document/primary%3APictures%2FPixEz",
            ),
        )
    }

    @Test
    fun `无法解析时原样返回 URI 文本`() {
        val raw = "content://com.example.provider/opaque"
        assertEquals(raw, SafTreeUriDisplay.label(raw))
        assertEquals("", SafTreeUriDisplay.label(null))
        assertEquals("", SafTreeUriDisplay.label("   "))
    }

    @Test
    fun `非 primary 文档 ID 保留原始 ID`() {
        assertTrue(
            SafTreeUriDisplay.label(
                "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3APixEz",
            ).startsWith("1A2B-3C4D"),
        )
    }
}
