package com.perol.pixez.shared.platform

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.Path
import okio.Path.Companion.toPath

/**
 * 动图 Zip 流式解压测试（desktop 实现，android 实现同构）：
 * 验证逐 entry 流式落盘、目录层级剥离、目录项跳过与空包处理；
 * 实现不再将 zip 与全部帧字节整体驻留内存（D-7）。
 */
class UgoiraZipExtractorTest {

    private fun zipOf(vararg entries: Pair<String, ByteArray>): Path {
        val zipFile = Files.createTempFile("ugoira-test", ".zip")
        ZipOutputStream(zipFile.toFile().outputStream()).use { zos ->
            entries.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return zipFile.toAbsolutePath().toString().toPath()
    }

    private fun framesDir(): Path = Files.createTempDirectory("ugoira-frames").toAbsolutePath().toString().toPath()

    @Test
    fun `逐 entry 落盘并以帧路径返回且内容完整`() {
        val zipPath = zipOf(
            "000000.jpg" to byteArrayOf(1, 2, 3),
            "000001.jpg" to byteArrayOf(4, 5),
        )
        val dir = framesDir()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir)

        assertEquals(2, frames.size)
        val written = frames.map { it.toFile() }
        assertTrue(written.all { it.exists() }, "返回的帧路径应已落盘")
        assertTrue(written[0].readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(written[1].readBytes().contentEquals(byteArrayOf(4, 5)))
    }

    @Test
    fun `目录层级被剥离仅保留文件名`() {
        val zipPath = zipOf(
            "ugoira/frames/000000.jpg" to byteArrayOf(9),
            "nested/deep/dir/000001.jpg" to byteArrayOf(8),
        )
        val dir = framesDir()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir)

        assertEquals(setOf("000000.jpg", "000001.jpg"), frames.map { it.name }.toSet(), "文件名应剥离目录层级")
        assertEquals(9, (dir / "000000.jpg".toPath()).toFile().readBytes()[0].toInt())
    }

    @Test
    fun `目录条目被跳过`() {
        val zipPath = zipOf(
            "frames/" to ByteArray(0),
            "frames/000000.jpg" to byteArrayOf(7),
        )
        val dir = framesDir()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir)

        assertEquals(setOf("000000.jpg"), frames.map { it.name }.toSet())
        assertFalse(File(dir.toFile(), "frames").exists(), "目录条目不应落盘")
    }

    @Test
    fun `反斜杠路径穿越条目被拒绝且不写出目标目录`() {
        val zipPath = zipOf(
            "..\\..\\evil.png" to byteArrayOf(1),
            "frames\\000000.jpg" to byteArrayOf(2),
        )
        val dir = framesDir()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir)

        // 所有条目剥离目录分隔符（含 Windows 反斜杠）后写入 framesDir，绝不出目录
        assertEquals(setOf("evil.png", "000000.jpg"), frames.map { it.name }.toSet())
        assertEquals(1, (dir / "evil.png".toPath()).toFile().readBytes()[0].toInt())
    }

    @Test
    fun `超过单条目上限时立即终止并清理已写帧`() {
        // 超限条目后仍有有效帧，失败结果可确认解包没有继续处理后续条目。
        val zipPath = zipOf(
            "000000.jpg" to byteArrayOf(1),
            "big.bin" to ByteArray(65 * 1024 * 1024),
            "000001.jpg" to byteArrayOf(3),
        )
        val dir = framesDir()

        kotlin.test.assertFailsWith<IllegalStateException>("单条目超过 64MB 应终止解包") {
            UgoiraZipExtractor().extractFrames(zipPath, dir)
        }

        assertTrue(dir.toFile().list().isNullOrEmpty(), "超限失败不得残留先前帧、当前临时文件或后续帧")
    }

    @Test
    fun `空 zip 返回空列表`() {
        val zipPath = zipOf()
        val dir = framesDir()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir)

        assertTrue(frames.isEmpty())
    }

    @Test
    fun `超过最大条目数限制的 zip 压缩炸弹被拒绝`() {
        val dir = framesDir()
        val zipFile = Files.createTempFile("ugoira-many-entries", ".zip")
        ZipOutputStream(zipFile.toFile().outputStream()).use { zos ->
            for (i in 0 until 520) {
                zos.putNextEntry(ZipEntry("%06d.jpg".format(i)))
                zos.write(byteArrayOf(1))
                zos.closeEntry()
            }
        }
        val zipPath = zipFile.toAbsolutePath().toString().toPath()

        kotlin.test.assertFailsWith<IllegalStateException>("超过 512 条目应被拒绝") {
            UgoiraZipExtractor().extractFrames(zipPath, dir)
        }
    }

    @Test
    fun `总解压字节超过 256MB 上限的 zip 被拒绝`() {
        val dir = framesDir()
        val chunk = ByteArray(60 * 1024 * 1024)
        val zipPath = zipOf(
            "000000.jpg" to chunk,
            "000001.jpg" to chunk,
            "000002.jpg" to chunk,
            "000003.jpg" to chunk,
            "000004.jpg" to chunk,
        )

        kotlin.test.assertFailsWith<IllegalStateException>("总解压大小 300MB 超过 256MB 应被拒绝") {
            UgoiraZipExtractor().extractFrames(zipPath, dir)
        }

        assertTrue(dir.toFile().list().isNullOrEmpty(), "失败解包不得残留当前写入中的半帧或先前帧")
    }

    @Test
    fun `同次解包折叠到同一文件名的后续帧不得覆盖先写帧`() {
        val zipPath = zipOf(
            "a/000000.jpg" to byteArrayOf(11, 12),
            "b/000000.jpg" to byteArrayOf(91, 92, 93),
            "c/000001.jpg" to byteArrayOf(21, 22),
        )
        val dir = framesDir()
        val reportedCounts = mutableListOf<Int>()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir) { reportedCounts += it }

        assertEquals(listOf("000000.jpg", "000001.jpg"), frames.map { it.name }, "重名条目只应产生一帧且不能丢失后续不重名帧")
        assertEquals(listOf(1, 2), reportedCounts, "被跳过的重名条目不得计入已提取帧进度")
        assertTrue(frames[0].toFile().readBytes().contentEquals(byteArrayOf(11, 12)), "首个有效帧内容不得被后一个同名条目覆盖")
        assertTrue(frames[1].toFile().readBytes().contentEquals(byteArrayOf(21, 22)), "不重名的后续帧应保持完整")
        assertEquals(setOf("000000.jpg", "000001.jpg"), dir.toFile().list()?.toSet(), "帧目录不得留下覆盖写入的额外或缺失结果")
    }

    @Test
    fun `不同路径分隔符折叠后的同名帧也只保留首次成功提取`() {
        val zipPath = zipOf(
            "frames\\000009.jpg" to byteArrayOf(61, 62, 63),
            "other/nested/000009.jpg" to byteArrayOf(71, 72),
            "root/000010.jpg" to byteArrayOf(81, 82),
        )
        val dir = framesDir()
        val reportedCounts = mutableListOf<Int>()

        val frames = UgoiraZipExtractor().extractFrames(zipPath, dir) { reportedCounts += it }

        assertEquals(listOf("000009.jpg", "000010.jpg"), frames.map { it.name }, "反斜杠与正斜杠路径归一后重名的条目不得重复返回")
        assertEquals(listOf(1, 2), reportedCounts, "仅成功保留的帧才上报提取进度")
        assertTrue(frames[0].toFile().readBytes().contentEquals(byteArrayOf(61, 62, 63)), "重名后写条目必须跳过，首个有效帧内容应保持原样")
        assertTrue(frames[1].toFile().readBytes().contentEquals(byteArrayOf(81, 82)), "其他独立帧应正常提取")
    }
}
