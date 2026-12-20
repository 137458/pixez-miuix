package com.perol.pixez.shared.platform

import com.perol.pixez.shared.network.sha256File
import java.io.File
import java.nio.file.Files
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

/** 原子替换已下载的更新包。临时文件与目标文件同目录，因此位于同一文件系统。 */
internal fun moveUpdateFileAtomically(tempFile: File, targetFile: File) {
    Files.move(tempFile.toPath(), targetFile.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
}
