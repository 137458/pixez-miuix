package com.perol.pixez.shared.platform

/**
 * 保存方式：与 [com.perol.pixez.shared.data.settings.SettingsRepository.saveMode] 的存储值一一对应。
 *
 * 0 = MediaStore 系统相册（图片落公共 Pictures/PixEz，ZIP 落公共 Downloads/PixEz）；
 * 1 = SAF 自选目录（文件写入用户通过 ACTION_OPEN_DOCUMENT_TREE 授权并持久化的 tree URI）。
 * 历史取值 2（旧版绝对路径直写）在 Android 11+ 分区存储下不可用，一律按 MediaStore 处理。
 */
enum class SaveMode {
    /** MediaStore 系统相册。 */
    MEDIA_STORE,

    /** SAF 自选目录。 */
    SAF;

    companion object {
        const val STORAGE_MEDIA_STORE: Int = 0
        const val STORAGE_SAF: Int = 1

        /**
         * 存储值 → 保存方式：仅 1 走 SAF，其余（0、历史值 2、未知值）一律回落 MediaStore。
         * 仓库侧已 coerce 到 0..1，这里再归一一次，保证旧数据与脏数据不会走进 SAF 分支。
         */
        fun fromStorageValue(value: Int): SaveMode =
            if (value == STORAGE_SAF) SAF else MEDIA_STORE
    }
}

/**
 * SAF 目标相对路径解析：把「子目录 + 文件名」拆成逐级文档名。
 *
 * 文件名允许含 `/`（脚本文件名模式下可能出现），此时按多级子目录逐级创建；
 * 每一级都必须通过 [FileNamePolicy.requireSafeBaseName]，因此 `..`、控制字符与空段会直接失败，
 * 与 MediaStore 分支「含目录分隔符即失败」的既有安全口径一致，不会静默改名。
 */
object SafPathPolicy {
    /**
     * @param fileName 最终文件名（可含 `/` 表示多级子目录）。
     * @param subDir 可选子目录（作者文件夹 / NSFW 文件夹），逐级清洗非法字符。
     * @return 自 tree 根向下的文档名序列，最后一段为文件名。
     */
    fun relativeSegments(fileName: String, subDir: String? = null): List<String> {
        val dirSegments = subDir?.trim()?.takeIf { it.isNotBlank() }
            ?.split('/')
            ?.filter { it.isNotBlank() }
            ?.map { FileNamePolicy.sanitizeSegment(it.trim()) }
            .orEmpty()
        val nameSegments = fileName.trim().split('/').filter { it.isNotBlank() }
        require(nameSegments.isNotEmpty()) { "SAF 目标文件名为空" }
        nameSegments.forEach { FileNamePolicy.requireSafeBaseName(it) }
        return dirSegments + nameSegments
    }
}

/** 落盘 MIME 推导：MediaStore 分支与 SAF 分支共用同一份口径。 */
internal object SaveMimeTypes {
    fun of(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "zip" -> "application/zip"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
}

/**
 * SAF tree URI 的可读展示：无法解析为文档 ID 时原样返回 URI 文本，绝不抛出。
 * 纯字符串处理，不触碰 Android API，供设置页与单测共用。
 */
object SafTreeUriDisplay {
    private const val TREE_MARKER = "/tree/"
    private const val DOCUMENT_MARKER = "/document/"

    /** 返回可读目录名（如 `Pictures/PixEz`）；空输入返回空串；无法解析返回原始 URI 文本。 */
    fun label(treeUri: String?): String {
        val raw = treeUri?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        // substringBefore 的 missingDelimiterValue 默认是原串：这里不能传 ""，否则没有 /document/ 段的
        // 常见 tree URI 会被截成空串并原样回退成 URI 文本。
        val encodedDocId = raw.substringAfter(TREE_MARKER, "").substringBefore(DOCUMENT_MARKER)
        if (encodedDocId.isEmpty()) return raw
        val decoded = percentDecode(encodedDocId) ?: return raw
        val readable = decoded.removePrefix("primary:")
        return readable.ifBlank { raw }
    }

    /**
     * 纯 Kotlin 百分号解码（UTF-8），非法转义返回 null。
     *
     * 不使用 java.net.URLDecoder：Android 单元测试的 mockable android.jar 会把它桩成返回 null，
     * 且它会把  当成空格，而文档 ID 里的  是字面字符。
     */
    private fun percentDecode(text: String): String? {
        if (!text.contains('%')) return text
        val bytes = java.io.ByteArrayOutputStream(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == '%') {
                if (index + 2 >= text.length) return null
                val value = text.substring(index + 1, index + 3).toIntOrNull(16) ?: return null
                if (value !in 0..255) return null
                bytes.write(value)
                index += 3
            } else {
                bytes.write(char.toString().toByteArray(Charsets.UTF_8))
                index += 1
            }
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
