package com.perol.pixez.shared.platform

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.perol.pixez.shared.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/**
 * SAF 目录授权状态读写。
 *
 * 持久化键名固定为 [KEY_SAF_TREE_URI]，只用 [SettingsRepository] 已有的通用 API（getString/setString），
 * 不新增设置属性，也不改 SettingsRepository 本身。
 */
interface SafTreeUriStore {
    /** 当前持久化的 tree URI；未授权或已清空时返回 null。 */
    fun readTreeUri(): String?

    /** 写入（null/空串表示清除授权）。 */
    fun writeTreeUri(treeUri: String?)
}

/** 基于 [SettingsRepository] 通用键值 API 的默认实现。 */
class SettingsSafTreeUriStore(
    private val settingsRepository: SettingsRepository,
) : SafTreeUriStore {
    override fun readTreeUri(): String? =
        settingsRepository.getString(KEY_SAF_TREE_URI)?.takeIf { it.isNotBlank() }

    override fun writeTreeUri(treeUri: String?) {
        // setString 的可空入参在底层 Settings 上行为不一致，统一写空串表示「无授权」。
        settingsRepository.setString(KEY_SAF_TREE_URI, treeUri.orEmpty())
    }

    companion object {
        const val KEY_SAF_TREE_URI = "saf_tree_uri"
    }
}

/**
 * SAF 目录选择器：拉起 ACTION_OPEN_DOCUMENT_TREE 并等待用户结果。
 *
 * 取消或无法拉起时返回 null；调用方据此判定「本次保存失败」。
 */
interface SafTreePicker {
    suspend fun pickTreeUri(): String?
}

/**
 * SAF 文档树访问抽象：把 DocumentsContract 隔离在 Android 实现里，
 * 使路径解析与写入流程可在 JVM 单测中用内存替身验证。
 */
interface SafDocumentTree {
    /** 把持久化的 tree URI 归一化为可直接作为父节点的文档 URI；无法解析时返回 null。 */
    fun rootDocumentUri(treeUri: String): String?

    /** 查找父文档下的同名子文档；不存在返回 null。 */
    fun findChild(parentDocumentUri: String, displayName: String): String?

    /** 在父文档下创建目录并返回其文档 URI。 */
    fun createDirectory(parentDocumentUri: String, displayName: String): String

    /** 在父文档下创建文件并返回其文档 URI。 */
    fun createFile(parentDocumentUri: String, displayName: String, mimeType: String): String

    /** 打开文档输出流（截断写入）。 */
    fun openOutputStream(documentUri: String): OutputStream
}

/** DocumentsContract 实现：唯一触碰 Android SAF API 的一层。 */
class AndroidSafDocumentTree : SafDocumentTree {

    override fun rootDocumentUri(treeUri: String): String? = runCatching {
        val tree = Uri.parse(treeUri)
        val docId = DocumentsContract.getTreeDocumentId(tree)
        DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
    }.getOrNull()

    override fun findChild(parentDocumentUri: String, displayName: String): String? {
        val resolver = resolver()
        val parent = Uri.parse(parentDocumentUri)
        val parentDocId = runCatching { DocumentsContract.getDocumentId(parent) }.getOrNull()
            ?: runCatching { DocumentsContract.getTreeDocumentId(parent) }.getOrNull()
            ?: return null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(parent, parentDocId)
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1) ?: continue
                if (name != displayName) continue
                val docId = cursor.getString(0) ?: continue
                return DocumentsContract.buildDocumentUriUsingTree(parent, docId).toString()
            }
        }
        return null
    }

    override fun createDirectory(parentDocumentUri: String, displayName: String): String =
        createDocument(parentDocumentUri, DocumentsContract.Document.MIME_TYPE_DIR, displayName)

    override fun createFile(parentDocumentUri: String, displayName: String, mimeType: String): String =
        createDocument(parentDocumentUri, mimeType, displayName)

    override fun openOutputStream(documentUri: String): OutputStream =
        resolver().openOutputStream(Uri.parse(documentUri), "wt")
            ?: throw IllegalStateException("无法打开 SAF 输出流: $documentUri")

    private fun createDocument(parentDocumentUri: String, mimeType: String, displayName: String): String {
        val created = DocumentsContract.createDocument(
            resolver(),
            Uri.parse(parentDocumentUri),
            mimeType,
            displayName,
        ) ?: throw IllegalStateException("SAF 创建文档失败: $displayName")
        return created.toString()
    }

    private fun resolver(): ContentResolver {
        val context = BrowserLauncherContext.applicationContext
            ?: throw IllegalStateException("BrowserLauncherContext 未初始化，无法获取 applicationContext")
        return context.contentResolver
    }
}

/** SAF 目录未授权（既无持久化授权，也无法在本次保存中取得）。 */
class SafTreeNotAuthorizedException(
    message: String = "SAF 目录未授权",
) : IllegalStateException(message)

/** 用户在目录选择器中取消：本次保存失败。 */
class SafDirectorySelectionCancelledException : IllegalStateException("用户取消 SAF 目录选择")

/**
 * SAF 保存器：把图片/ZIP 写入用户授权的 tree URI。
 *
 * - 子目录逐级 `findChild ?: createDirectory`（见 [SafPathPolicy]），文件名含 `/` 时同样逐级展开；
 * - 同名文件已存在时复用并截断重写，不新建，避免 DocumentsContract 自动改名成 `name (1)`；
 * - 所有写入共用一把进程级 [writeLock]，并发下载同名文件也不会产生 `name (1)`；
 * - 不走 MediaStore 插入：SAF 落盘的文件由系统文档提供方自行索引，重复插入只会产生第二份文件。
 */
class SafIllustSaver(
    private val documentTree: SafDocumentTree,
    private val treeUriStore: SafTreeUriStore,
) : IllustFileSaver {

    override suspend fun save(
        fileName: String,
        bytes: ByteArray,
        subDir: String?,
        customBasePath: String?,
    ): String = withContext(Dispatchers.IO) {
        // customBasePath（storePath）是 MediaStore 分支的公共目录基准名；SAF 分支以用户授权目录为基准，不复用。
        writeToTree(fileName, subDir) { output -> output.write(bytes) }
    }

    override suspend fun saveFromTempFile(
        fileName: String,
        tempFilePath: okio.Path,
        subDir: String?,
        customBasePath: String?,
    ): String = withContext(Dispatchers.IO) {
        val tempFile = File(tempFilePath.toString())
        require(tempFile.exists() && tempFile.length() > 0) { "临时文件不存在或为空: $tempFilePath" }
        try {
            writeToTree(fileName, subDir) { output ->
                tempFile.inputStream().use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun writeToTree(
        fileName: String,
        subDir: String?,
        writer: (OutputStream) -> Unit,
    ): String {
        val treeUri = treeUriStore.readTreeUri()?.takeIf { it.isNotBlank() }
            ?: throw SafTreeNotAuthorizedException()
        val root = documentTree.rootDocumentUri(treeUri)
            ?: throw SafTreeNotAuthorizedException("SAF 目录 URI 无法解析: $treeUri")
        val segments = SafPathPolicy.relativeSegments(fileName, subDir)
        val leafName = segments.last()
        val dirSegments = segments.dropLast(1)

        return writeLock.withLock {
            var parent = root
            for (segment in dirSegments) {
                parent = documentTree.findChild(parent, segment)
                    ?: documentTree.createDirectory(parent, segment)
            }
            val target = documentTree.findChild(parent, leafName)
                ?: documentTree.createFile(parent, leafName, SaveMimeTypes.of(leafName))
            documentTree.openOutputStream(target).use(writer)
            target
        }
    }

    private companion object {
        /** 进程级写入锁：串行化「查重 + 建目录 + 建文件 + 写流」，杜绝并发同名产生 `name (1)`。 */
        val writeLock = Mutex()
    }
}

/**
 * 保存方式路由：按 [SaveMode] 在 MediaStore 保存器与 SAF 保存器之间二选一。
 *
 * SAF 分支在未授权时先拉起目录选择（[SafTreePicker]），成功后持久化授权再落盘；
 * 用户取消或无法拉起时抛 [SafDirectorySelectionCancelledException]，本次保存按失败处理。
 */
class SaveModeSaver(
    private val modeProvider: () -> SaveMode,
    private val mediaStoreSaver: IllustFileSaver,
    private val safSaver: IllustFileSaver,
    private val treeUriStore: SafTreeUriStore,
    private val treePicker: SafTreePicker,
) : IllustFileSaver {

    /** 授权补齐锁：并发多页下载时只拉起一次目录选择，其余协程复用已写入的授权。 */
    private val authorizationLock = Mutex()

    override suspend fun save(
        fileName: String,
        bytes: ByteArray,
        subDir: String?,
        customBasePath: String?,
    ): String = route { saver ->
        saver.save(fileName, bytes, subDir = subDir, customBasePath = customBasePath)
    }

    override suspend fun saveFromTempFile(
        fileName: String,
        tempFilePath: okio.Path,
        subDir: String?,
        customBasePath: String?,
    ): String = route { saver ->
        saver.saveFromTempFile(fileName, tempFilePath, subDir = subDir, customBasePath = customBasePath)
    }

    private suspend fun route(block: suspend (IllustFileSaver) -> String): String {
        if (modeProvider() != SaveMode.SAF) return block(mediaStoreSaver)
        ensureTreeUri()
        return block(safSaver)
    }

    private suspend fun ensureTreeUri() {
        if (!treeUriStore.readTreeUri().isNullOrBlank()) return
        authorizationLock.withLock {
            if (!treeUriStore.readTreeUri().isNullOrBlank()) return@withLock
            val picked = treePicker.pickTreeUri()
                ?: throw SafDirectorySelectionCancelledException()
            treeUriStore.writeTreeUri(picked)
        }
    }
}
