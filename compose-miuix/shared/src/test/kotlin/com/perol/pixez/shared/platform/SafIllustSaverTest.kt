package com.perol.pixez.shared.platform

import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.repository.DownloadRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okio.Path
import okio.Path.Companion.toPath
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * SAF 保存器与保存方式路由的行为用例。
 *
 * SAF 写入走 [SafDocumentTree] 内存替身（不 Mock 被测逻辑本身），只替换 DocumentsContract 这一外部边界。
 */
class SafIllustSaverTest {

    // ---------- 替身 ----------

    private class RecordingSaver(private val tag: String) : IllustFileSaver {
        val calls = mutableListOf<String>()

        override suspend fun save(
            fileName: String,
            bytes: ByteArray,
            subDir: String?,
            customBasePath: String?,
        ): String {
            calls += "$tag:save:$fileName:$subDir:$customBasePath"
            return "$tag://$fileName"
        }

        override suspend fun saveFromTempFile(
            fileName: String,
            tempFilePath: Path,
            subDir: String?,
            customBasePath: String?,
        ): String {
            calls += "$tag:saveFromTempFile:$fileName:$subDir:$customBasePath"
            return "$tag://$fileName"
        }
    }

    private class FakeTreeUriStore(initial: String? = null) : SafTreeUriStore {
        var treeUri: String? = initial
            private set
        var writeCount = 0
            private set

        override fun readTreeUri(): String? = treeUri?.takeIf { it.isNotBlank() }

        override fun writeTreeUri(treeUri: String?) {
            writeCount++
            this.treeUri = treeUri
        }
    }

    private class FakeTreePicker(
        private val result: String?,
        private val delayMillis: Long = 0L,
    ) : SafTreePicker {
        var pickCount = 0
            private set

        override suspend fun pickTreeUri(): String? {
            pickCount++
            if (delayMillis > 0) delay(delayMillis)
            return result
        }
    }

    /** 内存文档树：记录父子关系与写入内容，可断言「逐级创建」与「不产生第二份同名文档」。 */
    private class InMemorySafTree : SafDocumentTree {
        private var seq = 0
        private val children = mutableMapOf<String, MutableMap<String, String>>()
        private val content = mutableMapOf<String, ByteArrayOutputStream>()

        var createDirectoryCount = 0
            private set
        var createFileCount = 0
            private set

        override fun rootDocumentUri(treeUri: String): String? =
            if (treeUri.isBlank()) null else "root:$treeUri"

        override fun findChild(parentDocumentUri: String, displayName: String): String? =
            children[parentDocumentUri]?.get(displayName)

        override fun createDirectory(parentDocumentUri: String, displayName: String): String {
            createDirectoryCount++
            val uri = "dir:$parentDocumentUri/$displayName#${seq++}"
            children.getOrPut(parentDocumentUri) { mutableMapOf() }[displayName] = uri
            children[uri] = mutableMapOf()
            return uri
        }

        override fun createFile(parentDocumentUri: String, displayName: String, mimeType: String): String {
            createFileCount++
            val uri = "file:$parentDocumentUri/$displayName#${seq++}"
            children.getOrPut(parentDocumentUri) { mutableMapOf() }[displayName] = uri
            content[uri] = ByteArrayOutputStream()
            return uri
        }

        override fun openOutputStream(documentUri: String): OutputStream {
            val out = content.getOrPut(documentUri) { ByteArrayOutputStream() }
            // 与生产实现的 "wt" 截断模式对齐。
            out.reset()
            return out
        }

        fun childNames(parentDocumentUri: String): Set<String> =
            children[parentDocumentUri]?.keys.orEmpty()

        fun childUri(parentDocumentUri: String, displayName: String): String =
            children[parentDocumentUri]?.get(displayName) ?: error("缺少子文档: $displayName")

        fun bytesOf(documentUri: String): ByteArray =
            content[documentUri]?.toByteArray() ?: error("缺少文档内容: $documentUri")
    }

    // 以接口类型持有：具体实现的覆写方法不带默认参数，接口声明才有。
    private fun newSaver(
        tree: InMemorySafTree,
        store: SafTreeUriStore,
    ): IllustFileSaver = SafIllustSaver(tree, store)

    // ---------- SafIllustSaver：路径解析与逐级创建 ----------

    @Test
    fun `子目录与文件名逐级创建并写入内容`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("content://tree/primary"))

        val saved = saver.save("sub/deep/1.jpg", "hello".toByteArray(), subDir = "NSFW")

        val root = "root:content://tree/primary"
        assertEquals(setOf("NSFW"), tree.childNames(root))
        val nsfw = tree.childUri(root, "NSFW")
        val sub = tree.childUri(nsfw, "sub")
        val deep = tree.childUri(sub, "deep")
        val leaf = tree.childUri(deep, "1.jpg")
        assertEquals(saved, leaf)
        assertEquals("hello", String(tree.bytesOf(leaf)))
    }

    @Test
    fun `重复保存复用既有目录与同名文档且内容被覆盖`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("content://tree/primary"))

        saver.save("a/1.jpg", "first".toByteArray(), subDir = "NSFW")
        val dirsAfterFirst = tree.createDirectoryCount
        val filesAfterFirst = tree.createFileCount
        saver.save("a/1.jpg", "second".toByteArray(), subDir = "NSFW")

        assertEquals(dirsAfterFirst, tree.createDirectoryCount, "已存在的目录必须复用，不得重复创建")
        assertEquals(filesAfterFirst, tree.createFileCount, "同名文件必须复用，不得产生 name (1)")
        val root = "root:content://tree/primary"
        val leaf = tree.childUri(tree.childUri(tree.childUri(root, "NSFW"), "a"), "1.jpg")
        assertEquals("second", String(tree.bytesOf(leaf)))
    }

    @Test
    fun `并发保存同名文件只产生一份文档`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("content://tree/primary"))

        val results = (0 until 8).map { index ->
            async { saver.save("same.jpg", "payload-$index".toByteArray()) }
        }.awaitAll()

        assertEquals(1, tree.createFileCount, "并发同名写入必须共用一把锁，只创建一份文档")
        assertEquals(1, results.toSet().size, "并发写入应落到同一文档 URI")
    }

    @Test
    fun `未授权时保存失败`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore(null))

        assertFailsWith<SafTreeNotAuthorizedException> {
            saver.save("1.jpg", "x".toByteArray())
        }
        assertEquals(0, tree.createFileCount)
    }

    @Test
    fun `tree URI 为空串时视为未授权`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("   "))

        assertFailsWith<SafTreeNotAuthorizedException> {
            saver.save("1.jpg", "x".toByteArray())
        }
    }

    @Test
    fun `从临时文件流式写入并消费临时文件`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("content://tree/primary"))
        val tempFile = Files.createTempFile("pixez_saf_test", ".zip").toFile()
        tempFile.writeText("PK_STREAMED")

        val saved = saver.saveFromTempFile("1_ugoira.zip", tempFile.absolutePath.toPath())

        assertEquals("PK_STREAMED", String(tree.bytesOf(saved)))
        assertTrue(!tempFile.exists(), "来源临时文件应在保存后被消费删除")
    }

    @Test
    fun `不存在的临时文件必须失败`() = runBlocking<Unit> {
        val tree = InMemorySafTree()
        val saver = newSaver(tree, FakeTreeUriStore("content://tree/primary"))
        val missing = File(Files.createTempDirectory("pixez_saf_missing").toFile(), "nope.tmp")

        assertFailsWith<IllegalArgumentException> {
            saver.saveFromTempFile("1.zip", missing.absolutePath.toPath())
        }
        assertEquals(0, tree.createFileCount)
    }

    // ---------- SaveModeSaver：saveMode 分支选择 ----------

    @Test
    fun `saveMode 为 0 时只走 MediaStore 保存器`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore("content://tree/primary")
        val picker = FakeTreePicker("content://tree/picked")
        val router: IllustFileSaver = SaveModeSaver({ SaveMode.MEDIA_STORE }, media, saf, store, picker)

        val path = router.save("1.jpg", "x".toByteArray(), subDir = "NSFW", customBasePath = "/storage/PixEz")

        assertEquals("media://1.jpg", path)
        assertEquals(listOf("media:save:1.jpg:NSFW:/storage/PixEz"), media.calls)
        assertTrue(saf.calls.isEmpty(), "MediaStore 分支不得触碰 SAF 保存器")
        assertEquals(0, picker.pickCount)
    }

    @Test
    fun `saveMode 为 1 且已授权时直接走 SAF 保存器`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore("content://tree/primary")
        val picker = FakeTreePicker("content://tree/picked")
        val router: IllustFileSaver = SaveModeSaver({ SaveMode.SAF }, media, saf, store, picker)

        val path = router.save("1.jpg", "x".toByteArray())

        assertEquals("saf://1.jpg", path)
        assertEquals(listOf("saf:save:1.jpg:null:null"), saf.calls)
        assertTrue(media.calls.isEmpty())
        assertEquals(0, picker.pickCount, "已授权时不得重复拉起目录选择")
        assertEquals(0, store.writeCount)
    }

    @Test
    fun `saveMode 为 1 且未授权时先拉起目录选择并持久化授权`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore(null)
        val picker = FakeTreePicker("content://tree/picked")
        val router: IllustFileSaver = SaveModeSaver({ SaveMode.SAF }, media, saf, store, picker)

        val path = router.save("1.jpg", "x".toByteArray())

        assertEquals("saf://1.jpg", path)
        assertEquals(1, picker.pickCount)
        assertEquals("content://tree/picked", store.treeUri)
        assertEquals(1, store.writeCount)
        assertTrue(media.calls.isEmpty())
    }

    @Test
    fun `saveMode 为 1 且用户取消选择时本次保存失败且不落盘`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore(null)
        val picker = FakeTreePicker(null)
        val router: IllustFileSaver = SaveModeSaver({ SaveMode.SAF }, media, saf, store, picker)

        assertFailsWith<SafDirectorySelectionCancelledException> {
            router.save("1.jpg", "x".toByteArray())
        }

        assertEquals(1, picker.pickCount)
        assertEquals(0, store.writeCount, "取消时不得写入授权")
        assertTrue(media.calls.isEmpty() && saf.calls.isEmpty(), "取消时两个保存器都不得被调用")
    }

    @Test
    fun `历史值 2 归一后走 MediaStore 保存器`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore(null)
        val picker = FakeTreePicker("content://tree/picked")
        val router: IllustFileSaver = SaveModeSaver(
            { SaveMode.fromStorageValue(2) },
            media,
            saf,
            store,
            picker,
        )

        router.save("1.jpg", "x".toByteArray())

        assertEquals(1, media.calls.size)
        assertTrue(saf.calls.isEmpty())
        assertEquals(0, picker.pickCount, "归一为 MediaStore 后不得拉起目录选择")
    }

    @Test
    fun `并发未授权保存只拉起一次目录选择`() = runBlocking<Unit> {
        val media = RecordingSaver("media")
        val saf = RecordingSaver("saf")
        val store = FakeTreeUriStore(null)
        val picker = FakeTreePicker("content://tree/picked", delayMillis = 20L)
        val router: IllustFileSaver = SaveModeSaver({ SaveMode.SAF }, media, saf, store, picker)

        (0 until 4).map { async { router.save("1.jpg", "x".toByteArray()) } }.awaitAll()

        assertEquals(1, picker.pickCount, "并发保存共用一次目录选择")
        assertEquals(1, store.writeCount)
        assertEquals(4, saf.calls.size)
    }

    // ---------- DownloadRepository：saveMode 接线 ----------

    private fun dummyIllust(id: Long = 888999L): Illust = Illust(
        id = id,
        title = "Save Mode Target",
        type = "illust",
        imageUrls = ImageUrls(
            squareMedium = "https://i.pximg.net/sq.jpg",
            medium = "https://i.pximg.net/med.jpg",
            large = "https://i.pximg.net/large.jpg",
        ),
        caption = "caption",
        restrict = 0,
        user = IllustUser(
            id = 7890L,
            name = "ArtistA",
            account = "artist_a",
            profileImageUrls = IllustProfileImageUrls(""),
            isFollowed = false,
        ),
        tags = emptyList(),
        tools = emptyList(),
        createDate = "2026-01-01",
        pageCount = 1,
        width = 1000,
        height = 1000,
        sanityLevel = 2,
        xRestrict = 0,
        series = null,
        metaSinglePage = null,
        metaPages = emptyList(),
        totalView = 100,
        totalBookmarks = 50,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        illustAIType = 1,
        illustBookStyle = 0,
    )

    /** 默认设置下作者子目录名为 `ArtistA_7890`（singleFolder 默认 false）。 */
    private val authorDir = "ArtistA_7890"

    @Test
    fun `saveMode 为 SAF 且已授权时动图 zip 走 SAF 落盘`() = runBlocking<Unit> {
        val settings = SettingsRepository(InMemorySettings())
        settings.saveMode = 1
        settings.setString(SettingsSafTreeUriStore.KEY_SAF_TREE_URI, "content://tree/primary")
        val tree = InMemorySafTree()
        val media = RecordingSaver("media")
        val picker = FakeTreePicker("content://tree/picked")
        val repo = DownloadRepository(
            saver = media,
            settingsRepository = settings,
            safTreePicker = picker,
            safSaverFactory = { store -> SafIllustSaver(tree, store) },
        )

        val savedPath = repo.saveUgoiraZip(
            illust = dummyIllust(),
            bytes = "PK_SAF".encodeToByteArray(),
            zipUrl = "https://i.pximg.net/ugoira600x600.zip",
        )

        assertTrue(media.calls.isEmpty(), "SAF 模式不得调用 MediaStore 保存器")
        assertEquals(0, picker.pickCount, "已授权时不得拉起目录选择")
        val leaf = tree.childUri(tree.childUri("root:content://tree/primary", authorDir), "888999_ugoira.zip")
        assertEquals(leaf, savedPath)
        assertEquals("PK_SAF", String(tree.bytesOf(leaf)))
    }

    @Test
    fun `saveMode 为 SAF 且未授权时下载流程拉起目录选择`() = runBlocking<Unit> {
        val settings = SettingsRepository(InMemorySettings())
        settings.saveMode = 1
        val tree = InMemorySafTree()
        val picker = FakeTreePicker("content://tree/picked")
        val repo = DownloadRepository(
            saver = RecordingSaver("media"),
            settingsRepository = settings,
            safTreePicker = picker,
            safSaverFactory = { store -> SafIllustSaver(tree, store) },
        )

        repo.saveUgoiraZip(
            illust = dummyIllust(id = 889000L),
            bytes = "PK_SAF_PICKED".encodeToByteArray(),
            zipUrl = "https://i.pximg.net/ugoira600x600.zip",
        )

        assertEquals(1, picker.pickCount)
        assertEquals(
            "content://tree/picked",
            settings.getString(SettingsSafTreeUriStore.KEY_SAF_TREE_URI),
            "选中的目录必须持久化到 saf_tree_uri",
        )
        val leaf = tree.childUri(tree.childUri("root:content://tree/picked", authorDir), "889000_ugoira.zip")
        assertEquals("PK_SAF_PICKED", String(tree.bytesOf(leaf)))
    }

    @Test
    fun `saveMode 为 SAF 且用户取消时动图保存失败`() = runBlocking<Unit> {
        val settings = SettingsRepository(InMemorySettings())
        settings.saveMode = 1
        val tree = InMemorySafTree()
        val media = RecordingSaver("media")
        val repo = DownloadRepository(
            saver = media,
            settingsRepository = settings,
            safTreePicker = FakeTreePicker(null),
            safSaverFactory = { store -> SafIllustSaver(tree, store) },
        )

        val failure = runCatching {
            repo.saveUgoiraZip(
                illust = dummyIllust(id = 889002L),
                bytes = "PK_CANCEL".encodeToByteArray(),
                zipUrl = "https://i.pximg.net/ugoira600x600.zip",
            )
        }

        assertTrue(failure.isFailure, "取消目录选择时本次保存必须失败")
        assertTrue(media.calls.isEmpty())
        assertEquals(0, tree.createFileCount, "取消时不得落盘")
    }

    @Test
    fun `saveMode 为 0 时动图 zip 仍走注入的保存器`() = runBlocking<Unit> {
        val settings = SettingsRepository(InMemorySettings())
        settings.saveMode = 0
        val media = RecordingSaver("media")
        val picker = FakeTreePicker("content://tree/picked")
        val repo = DownloadRepository(
            saver = media,
            settingsRepository = settings,
            safTreePicker = picker,
            safSaverFactory = { store -> SafIllustSaver(InMemorySafTree(), store) },
        )

        val savedPath = repo.saveUgoiraZip(
            illust = dummyIllust(id = 889001L),
            bytes = "PK_MEDIA".encodeToByteArray(),
            zipUrl = "https://i.pximg.net/ugoira600x600.zip",
        )

        assertEquals("media://889001_ugoira.zip", savedPath)
        assertEquals(0, picker.pickCount)
    }
}
