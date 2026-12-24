package com.perol.pixez.shared.platform

import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 插画保存抽象接口，供生产端平台实现与 JVM 测试替身共用。
 */
interface IllustFileSaver {
    suspend fun save(
        fileName: String,
        bytes: ByteArray,
        subDir: String? = null,
        customBasePath: String? = null,
    ): String

    suspend fun saveFromTempFile(
        fileName: String,
        tempFilePath: okio.Path,
        subDir: String? = null,
        customBasePath: String? = null,
    ): String
}

/** 同一 MediaStore 目标的完整写入事务必须串行，避免并发保存互相清理记录。 */
internal object MediaStoreSaveCoordinator {
    private data class SaveKey(
        val collection: String,
        val relativePath: String,
        val fileName: String,
    )

    private class LockEntry(
        val mutex: Mutex = Mutex(),
        var users: Int = 0,
    )

    private val entries = mutableMapOf<SaveKey, LockEntry>()

    suspend fun <T> withLock(
        collection: String,
        relativePath: String,
        fileName: String,
        block: suspend () -> T,
    ): T {
        val key = SaveKey(collection, relativePath, fileName)
        val entry = synchronized(entries) {
            entries.getOrPut(key) { LockEntry() }.also { it.users++ }
        }

        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(entries) {
                entry.users--
                if (entry.users == 0 && entries[key] === entry) {
                    entries.remove(key)
                }
            }
        }
    }
}

internal fun requireMediaStorePublish(updatedRows: Int, displayErrorName: String) {
    if (updatedRows <= 0) {
        throw IllegalStateException("MediaStore 发布失败: $displayErrorName")
    }
}

/**
 * 先发布新记录再清理旧同名记录，避免发布失败时丢失既有文件；
 * 若发布瞬间因旧记录仍存在导致 MediaStore 自动附加 `(1)` 后缀，则在删旧后把 DISPLAY_NAME 还原回目标文件名。
 */
internal fun publishAndDeduplicateMediaStoreRecord(
    targetFileName: String,
    displayErrorName: String,
    publish: () -> Int,
    deletePrevious: () -> Unit,
    queryDisplayName: () -> String?,
    renameToTarget: () -> Unit,
) {
    val updatedRows = publish()
    requireMediaStorePublish(updatedRows, displayErrorName)

    try {
        deletePrevious()
    } catch (_: Throwable) {
        // 旧记录清理失败不回滚已发布的新文件。
    }

    val actualName = try {
        queryDisplayName()
    } catch (_: Throwable) {
        null
    }
    if (!actualName.isNullOrBlank() && actualName != targetFileName) {
        try {
            renameToTarget()
        } catch (_: Throwable) {
            // 还原目标文件名失败不回滚已发布的新文件。
        }
    }
}

/**
 * Android 平台实现：将图片保存到公共 Pictures/PixEz 目录（ZIP 保存到公共 Downloads/PixEz 目录），并刷新 MediaStore。
 */
class IllustSaver : IllustFileSaver {
    override suspend fun save(
        fileName: String,
        bytes: ByteArray,
        subDir: String?,
        customBasePath: String?,
    ): String = withContext(Dispatchers.IO) {
        val target = resolveSaveTarget(fileName, subDir, customBasePath)
        val context = BrowserLauncherContext.applicationContext
            ?: throw IllegalStateException("BrowserLauncherContext 未初始化，无法获取 applicationContext")

        // minSdk 31 恒高于 Q（29）：分区存储恒可用，旧的公共目录直写 + MediaStore 刷新回退已删除。
        saveToMediaStoreQ(
            resolver = context.contentResolver,
            targetUri = target.uri,
            safeFileName = target.safeFileName,
            displayErrorName = fileName,
            mimeType = target.mimeType,
            relativePath = target.relativePath,
            writer = { outputStream -> outputStream.write(bytes) },
        ).toString()
    }

    override suspend fun saveFromTempFile(
        fileName: String,
        tempFilePath: okio.Path,
        subDir: String?,
        customBasePath: String?,
    ): String = withContext(Dispatchers.IO) {
        val target = resolveSaveTarget(fileName, subDir, customBasePath)
        val context = BrowserLauncherContext.applicationContext
            ?: throw IllegalStateException("BrowserLauncherContext 未初始化，无法获取 applicationContext")

        val tempFile = File(tempFilePath.toString())
        require(tempFile.exists() && tempFile.length() > 0) { "临时文件不存在或为空: $tempFilePath" }

        try {
            // minSdk 31 恒高于 Q（29）：同 save()，分区存储单路径即可。
            saveToMediaStoreQ(
                resolver = context.contentResolver,
                targetUri = target.uri,
                safeFileName = target.safeFileName,
                displayErrorName = fileName,
                mimeType = target.mimeType,
                relativePath = target.relativePath,
                writer = { output ->
                    tempFile.inputStream().use { input ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                },
            ).toString()
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * 文件名、MIME、目标集合与相对目录的推导在 [save] 与 [saveFromTempFile] 之间原本逐行重复两份，
     * 两处都改才正确；这里收敛成一份，两条路径都只消费结果。
     */
    private fun resolveSaveTarget(fileName: String, subDir: String?, customBasePath: String?): SaveTarget {
        val safeFileName = FileNamePolicy.requireSafeBaseName(fileName)
        val isZip = fileName.endsWith(".zip", ignoreCase = true)
        val relativeSubDir = if (!subDir.isNullOrBlank()) {
            File.separator + FileNamePolicy.sanitizeSegment(subDir.trim())
        } else ""
        val baseFolderName = customBasePath?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            FileNamePolicy.sanitizeSegment(File(raw).name).takeIf { it.isNotBlank() }
        } ?: "PixEz"
        return if (isZip) {
            SaveTarget(
                safeFileName = safeFileName,
                mimeType = "application/zip",
                uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                relativePath = Environment.DIRECTORY_DOWNLOADS + File.separator + baseFolderName + relativeSubDir,
            )
        } else {
            SaveTarget(
                safeFileName = safeFileName,
                mimeType = getMimeType(fileName),
                uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                relativePath = Environment.DIRECTORY_PICTURES + File.separator + baseFolderName + relativeSubDir,
            )
        }
    }

    private class SaveTarget(
        val safeFileName: String,
        val mimeType: String,
        val uri: android.net.Uri,
        val relativePath: String,
    )

    private suspend fun saveToMediaStoreQ(
        resolver: android.content.ContentResolver,
        targetUri: android.net.Uri,
        safeFileName: String,
        displayErrorName: String,
        mimeType: String,
        relativePath: String,
        writer: (java.io.OutputStream) -> Unit,
    ): android.net.Uri = MediaStoreSaveCoordinator.withLock(
        collection = targetUri.toString(),
        relativePath = relativePath,
        fileName = safeFileName,
    ) {
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(targetUri, contentValues)
            ?: throw IllegalStateException("MediaStore 插入失败: $displayErrorName")

        try {
            resolver.openOutputStream(uri)?.use(writer)
                ?: throw IllegalStateException("无法打开输出流: $displayErrorName")

            publishAndDeduplicateMediaStoreRecord(
                targetFileName = safeFileName,
                displayErrorName = displayErrorName,
                publish = {
                    contentValues.clear()
                    contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, contentValues, null, null)
                },
                deletePrevious = {
                    resolver.delete(
                        targetUri,
                        "${MediaStore.MediaColumns._ID} != ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND (${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?)",
                        arrayOf(
                            uri.lastPathSegment.orEmpty(),
                            safeFileName,
                            relativePath,
                            "$relativePath/",
                        ),
                    )
                },
                queryDisplayName = {
                    resolver.query(
                        uri,
                        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                },
                renameToTarget = {
                    contentValues.clear()
                    contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, safeFileName)
                    resolver.update(uri, contentValues, null, null)
                },
            )
            uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    // MIME 口径与 SAF 分支共用 [SaveMimeTypes]，两条保存路径不得各写一份映射。
    private fun getMimeType(fileName: String): String = SaveMimeTypes.of(fileName)
}
