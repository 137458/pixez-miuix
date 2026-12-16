package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.CRC32

internal data class DownloadCompletionReplayResult(
    val protectedIds: Set<Long>,
    val hasUnidentifiedTarget: Boolean,
)

private class JournalIdentityMismatchException(
    val payloadId: Long,
    fileName: String,
) : IOException("下载完成日志 ID 与文件名不匹配: $fileName")

/**
 * Durable compensation records for files that were saved before their history reached Success.
 *
 * Each history ID has its own atomically replaced file so concurrent downloads cannot overwrite
 * one another. Pending files are also replayable: a process may stop after syncing one but before
 * its atomic rename.
 */
internal class DownloadCompletionJournal(
    private val directory: File?,
) {
    private val mutex = Mutex()

    internal suspend fun recordCompletedTask(task: DownloadTaskHistory) = withContext(Dispatchers.IO) {
        require(task.id > 0L) { "完成历史必须有有效 ID" }
        require(task.status == DownloadStatus.Success) { "日志只接受成功历史" }

        mutex.withLock {
            val journalDirectory = requireWritableDirectory()
            val pending = File(journalDirectory, "${task.id}.${UUID.randomUUID()}.pending")
            val bytes = encode(task)
            FileOutputStream(pending).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            Files.move(
                pending.toPath(),
                File(journalDirectory, "${task.id}.completion").toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    internal suspend fun removeCompletedTask(id: Long) = withContext(Dispatchers.IO) {
        val journalDirectory = directory ?: return@withContext
        mutex.withLock {
            if (!journalDirectory.exists()) return@withLock
            val prefix = "$id."
            val files = journalDirectory.listFiles()
                ?: throw IOException("无法读取下载完成日志目录")
            files.filter {
                it.isFile &&
                    it.name.startsWith(prefix) &&
                    (it.name.endsWith(".completion") || it.name.endsWith(".pending"))
            }.forEach { file ->
                if (!file.delete() && file.exists()) {
                    throw IOException("无法删除下载完成日志: ${file.name}")
                }
            }
        }
    }

    internal suspend fun replay(historyRepository: DownloadHistoryRepository): DownloadCompletionReplayResult =
        withContext(Dispatchers.IO) {
        val journalDirectory = directory
            ?: throw IOException("下载完成日志目录不可用")
        mutex.withLock {
            if (!journalDirectory.exists()) {
                return@withLock DownloadCompletionReplayResult(emptySet(), hasUnidentifiedTarget = false)
            }
            if (!journalDirectory.isDirectory) {
                throw IOException("下载完成日志路径不是目录")
            }
            val files = journalDirectory.listFiles()
                ?: throw IOException("无法读取下载完成日志目录")
            val protectedIds = mutableSetOf<Long>()
            var hasUnidentifiedTarget = false
            files
                .filter { it.isFile && (it.name.endsWith(".completion") || it.name.endsWith(".pending")) }
                .sortedBy { it.name }
                .forEach { file ->
                    val fileId = journalFileId(file)
                    if (fileId == null) {
                        hasUnidentifiedTarget = true
                        Napier.w("下载完成日志文件名无法识别历史 ID，保留日志并跳过中断对账: ${file.name}")
                        return@forEach
                    }
                    try {
                        val task = decode(file)
                        historyRepository.saveTask(task)
                        if (!file.delete() && file.exists()) {
                            throw IOException("无法删除已回放的下载完成日志: ${file.name}")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: JournalIdentityMismatchException) {
                        protectedIds += fileId
                        protectedIds += e.payloadId
                        Napier.w("下载完成日志 ID 与文件名不匹配，暂不对账两个可能的历史 ID: $fileId, ${e.payloadId}", e)
                    } catch (e: Exception) {
                        protectedIds += fileId
                        Napier.w("下载完成日志回放失败，暂不对账该历史 ID: $fileId", e)
                    }
                }
            DownloadCompletionReplayResult(protectedIds, hasUnidentifiedTarget)
        }
    }

    private fun requireWritableDirectory(): File {
        val target = directory ?: throw IOException("下载完成日志目录不可用")
        if (!target.exists() && !target.mkdirs()) {
            throw IOException("无法创建下载完成日志目录")
        }
        if (!target.isDirectory) {
            throw IOException("下载完成日志路径不是目录")
        }
        return target
    }

    private fun encode(task: DownloadTaskHistory): ByteArray {
        val payload = ByteArrayOutputStream()
        DataOutputStream(payload).use { output ->
            output.writeInt(MAGIC)
            output.writeInt(VERSION)
            output.writeLong(task.id)
            output.writeLong(task.illustId)
            output.writeInt(task.pageIndex)
            output.writeString(task.title)
            output.writeString(task.userName)
            output.writeString(task.remoteUrl)
            output.writeString(task.fileName)
            output.writeBoolean(task.sanityLevel != null)
            task.sanityLevel?.let { output.writeInt(it) }
            output.writeLong(task.userId)
            output.writeBoolean(task.medium != null)
            task.medium?.let { output.writeString(it) }
        }

        val content = payload.toByteArray()
        if (content.size > MAX_RECORD_BYTES - CHECKSUM_BYTES) {
            throw IOException("下载完成日志记录过大")
        }
        val checksum = CRC32().apply { update(content) }.value.toInt()
        return ByteArrayOutputStream(content.size + CHECKSUM_BYTES).also { bytes ->
            DataOutputStream(bytes).use { output ->
                output.write(content)
                output.writeInt(checksum)
            }
        }.toByteArray()
    }

    private fun decode(file: File): DownloadTaskHistory {
        val size = file.length()
        if (size < MIN_RECORD_BYTES || size > MAX_RECORD_BYTES) {
            throw IOException("下载完成日志长度无效: ${file.name}")
        }
        val bytes = file.readBytes()
        val contentSize = bytes.size - CHECKSUM_BYTES
        val storedChecksum = DataInputStream(
            ByteArrayInputStream(bytes, contentSize, CHECKSUM_BYTES),
        ).use(DataInputStream::readInt)
        val actualChecksum = CRC32().apply { update(bytes, 0, contentSize) }.value.toInt()
        if (storedChecksum != actualChecksum) {
            throw IOException("下载完成日志校验失败: ${file.name}")
        }

        val input = DataInputStream(ByteArrayInputStream(bytes, 0, contentSize))
        val magic = input.readInt()
        val version = input.readInt()
        val id = input.readLong()
        val task = DownloadTaskHistory(
            id = id,
            illustId = input.readLong(),
            pageIndex = input.readInt(),
            title = input.readString(),
            userName = input.readString(),
            remoteUrl = input.readString(),
            fileName = input.readString(),
            status = DownloadStatus.Success,
            sanityLevel = if (input.readBoolean()) input.readInt() else null,
            userId = input.readLong(),
            medium = if (input.readBoolean()) input.readString() else null,
        )
        if (magic != MAGIC || version != VERSION || id <= 0L || input.available() != 0) {
            throw IOException("下载完成日志格式无效: ${file.name}")
        }
        val fileId = file.name.substringBefore('.').toLongOrNull()
        if (fileId != id) {
            throw JournalIdentityMismatchException(id, file.name)
        }
        return task
    }

    private fun journalFileId(file: File): Long? =
        file.name.substringBefore('.').toLongOrNull()?.takeIf { it > 0L }

    private fun DataOutputStream.writeString(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_STRING_BYTES) {
            throw IOException("下载完成日志字段过大")
        }
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readString(): String {
        val size = readInt()
        if (size < 0 || size > MAX_STRING_BYTES || size > available()) {
            throw IOException("下载完成日志字段长度无效")
        }
        val bytes = ByteArray(size)
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private companion object {
        const val MAGIC = 0x50585A44
        const val VERSION = 1
        const val CHECKSUM_BYTES = Int.SIZE_BYTES
        const val MIN_RECORD_BYTES = 8 + 8 + 8 + 4 + (4 * 4) + 2 + 8 + CHECKSUM_BYTES
        const val MAX_STRING_BYTES = 1 shl 20
        const val MAX_RECORD_BYTES = 4 shl 20
    }
}
