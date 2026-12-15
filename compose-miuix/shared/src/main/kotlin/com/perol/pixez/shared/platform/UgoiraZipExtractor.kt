package com.perol.pixez.shared.platform

import okio.Path

/**
 * 动图 Zip 包解压与帧提取器（委派至 JVM 实现）。
 */
class UgoiraZipExtractor {
    /**
     * 从磁盘上的 Ugoira Zip 压缩包流式解压帧文件至 [framesDir]：
     * 逐 entry 读流写盘（峰值内存仅单个帧），不将 zip 与全部帧字节整体驻留内存。
     *
     * 同一归档中剥离目录层级后重名的条目只保留首个成功落盘的帧，后续重名项跳过且不重复计入进度，
     * 防止后写帧覆盖已返回路径的内容或把同一路径重复列为多个动画帧。
     *
     * @return 已写入的帧文件路径列表（文件名已剥离目录层级，如 "000000.jpg"）。
     */
    fun extractFrames(
        zipPath: Path,
        framesDir: Path,
        onEntryExtracted: ((extractedCount: Int) -> Unit)? = null,
    ): List<Path> =
        extractUgoiraFramesJvm(zipPath, framesDir, onEntryExtracted)
}
