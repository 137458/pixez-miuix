package com.perol.pixez.shared.platform

import com.perol.pixez.shared.network.sha256File
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.CopyOption
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** 流式读取文件计算 SHA-256，避免整包载入内存；读取失败返回 null。 */
fun sha256HexOfFile(path: String): String? = runCatching {
    sha256File(File(path))
}.getOrNull()

/** 删除下载结果文件；返回是否删除成功（失败不影响状态复位）。 */
fun deleteUpdateFile(path: String): Boolean = runCatching {
    File(path).delete()
}.getOrDefault(false)

/** 原子替换已下载的更新包；在不支持 ATOMIC_MOVE 的 FUSE/外置缓存卷上回退为覆盖移动。 */
internal fun moveUpdateFileAtomically(tempFile: File, targetFile: File) {
    moveUpdateFileWithFallback(
        source = tempFile.toPath(),
        target = targetFile.toPath(),
        move = { source, target, options ->
            @Suppress("UNUSED_VARIABLE")
            val moved = Files.move(source, target, *options)
        },
    )
}

internal fun moveUpdateFileWithFallback(
    source: Path,
    target: Path,
    move: (Path, Path, Array<out CopyOption>) -> Unit,
) {
    try {
        move(source, target, arrayOf(ATOMIC_MOVE, REPLACE_EXISTING))
    } catch (_: AtomicMoveNotSupportedException) {
        move(source, target, arrayOf(REPLACE_EXISTING))
    }
}
