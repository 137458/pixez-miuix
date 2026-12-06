package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustTag
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.MetaPage
import com.perol.pixez.shared.data.model.MetaPageImageUrls
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.JsNameEvaluator
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TempDirIllustSaver
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 脚本文件名（fileNameEval / nameEval）接入 [DownloadRepository] 的行为测试。
 *
 * 引擎用替身注入，不触碰 WebView；模板路径的既有断言由 DownloadFileNameTest 守护，此处不改动。
 */
class DownloadFileNameEvalTest {

    private lateinit var tempDir: File
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("pixez_name_eval").toFile()
        settings = SettingsRepository(InMemorySettings())
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private class RecordingEvaluator(
        private val result: String? = null,
        private val failure: Throwable? = null,
    ) : JsNameEvaluator {
        val payloads = mutableListOf<String>()
        val scripts = mutableListOf<String>()
        val indices = mutableListOf<Int>()
        val mimes = mutableListOf<String>()

        override suspend fun eval(illustJson: String, script: String, index: Int, mime: String): String? {
            payloads += illustJson
            scripts += script
            indices += index
            mimes += mime
            failure?.let { throw it }
            return result
        }
    }

    private fun repository(evaluator: JsNameEvaluator): DownloadRepository = DownloadRepository(
        settingsRepository = settings,
        nameEvaluator = evaluator,
    )

    private fun illust(id: Long = 123456L, pageCount: Int = 2): Illust = Illust(
        id = id,
        title = "Script Artwork",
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
        tags = listOf(IllustTag(name = "tag")),
        createDate = "2026-01-01T00:00:00+09:00",
        pageCount = pageCount,
        width = 1920,
        height = 1080,
        sanityLevel = 2,
        xRestrict = 0,
        metaPages = listOf(
            MetaPage(
                imageUrls = MetaPageImageUrls(
                    squareMedium = "https://i.pximg.net/p0_sq.jpg",
                    medium = "https://i.pximg.net/p0_med.jpg",
                    large = "https://i.pximg.net/p0_large.jpg",
                    original = "https://i.pximg.net/img-original/img/123456_p0.jpg",
                ),
            ),
        ),
        totalView = 10,
        totalBookmarks = 5,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        illustAIType = 1,
        illustBookStyle = 0,
    )

    private fun enableScript(script: String = "function eval(illust, index, mime) { return 'x'; }") {
        settings.nameEval = script
        settings.fileNameEval = true
    }

    @Test
    fun `脚本启用时返回值原样作为最终文件名`() = runBlocking {
        enableScript()
        val evaluator = RecordingEvaluator(result = "SCRIPT_123456_1.jpg")

        val fileName = repository(evaluator).resolveFileName(
            illust = illust(),
            pageIndex = 1,
            remoteUrl = "https://i.pximg.net/img-original/img/123456_p1.jpg",
        )

        assertEquals("SCRIPT_123456_1.jpg", fileName, "脚本返回值即最终文件名，不追加扩展名")
        assertEquals(listOf(1), evaluator.indices, "分页序号必须透传")
        assertEquals(listOf("jpg"), evaluator.mimes, "mime 不得带前导点")
        assertEquals(listOf(settings.nameEval), evaluator.scripts)
        val payload = evaluator.payloads.single()
        assertTrue(payload.contains("\"id\":123456"), "作品 JSON 必须含 illust.id")
        assertTrue(payload.contains("\"name\":\"ArtistA\""), "作品 JSON 必须含 user.name")
        assertTrue(payload.contains("\"metaPages\""), "作品 JSON 必须含契约点名的 metaPages")
    }

    @Test
    fun `脚本返回值不做非法字符清洗`() = runBlocking {
        enableScript()
        val evaluator = RecordingEvaluator(result = "a/b*c")

        val fileName = repository(evaluator).resolveFileName(
            illust = illust(),
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/img-original/img/123456_p0.jpg",
        )

        assertEquals("a/b*c", fileName, "与上游一致：不过滤非法字符，由保存阶段校验拒绝")
    }

    @Test
    fun `脚本返回空或 null 时回落模板`() = runBlocking {
        enableScript()
        val templateName = "123456_p1.jpg"

        assertEquals(
            templateName,
            repository(RecordingEvaluator(result = "")).resolveFileName(
                illust = illust(),
                pageIndex = 1,
                remoteUrl = "https://i.pximg.net/img-original/img/123456_p1.jpg",
            ),
        )
        assertEquals(
            templateName,
            repository(RecordingEvaluator(result = null)).resolveFileName(
                illust = illust(),
                pageIndex = 1,
                remoteUrl = "https://i.pximg.net/img-original/img/123456_p1.jpg",
            ),
        )
    }

    @Test
    fun `开关关闭时不执行脚本`() = runBlocking {
        settings.nameEval = "function eval(illust, index, mime) { return 'x'; }"
        settings.fileNameEval = false
        val evaluator = RecordingEvaluator(result = "SCRIPT.jpg")

        val fileName = repository(evaluator).resolveFileName(
            illust = illust(),
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/img-original/img/123456_p0.jpg",
        )

        assertEquals("123456_p0.jpg", fileName)
        assertTrue(evaluator.scripts.isEmpty(), "开关关闭不得执行脚本")
    }

    @Test
    fun `脚本为空时自愈复位开关并回落模板`() = runBlocking {
        settings.fileNameEval = true
        settings.nameEval = ""
        val evaluator = RecordingEvaluator(result = "SCRIPT.jpg")

        val fileName = repository(evaluator).resolveFileName(
            illust = illust(),
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/img-original/img/123456_p0.jpg",
        )

        assertEquals("123456_p0.jpg", fileName)
        assertFalse(settings.fileNameEval, "脚本为空时开关必须自愈复位为 false")
        assertTrue(evaluator.scripts.isEmpty(), "自愈路径不得执行脚本")
    }

    @Test
    fun `引擎抛异常时回落模板且不中断下载命名`() = runBlocking {
        enableScript()
        val evaluator = RecordingEvaluator(failure = IllegalStateException("boom"))

        val fileName = repository(evaluator).resolveFileName(
            illust = illust(),
            pageIndex = 0,
            remoteUrl = "https://i.pximg.net/img-original/img/123456_p0.jpg",
        )

        assertEquals("123456_p0.jpg", fileName)
        assertEquals(1, evaluator.scripts.size, "引擎必须被调用过一次")
    }

    @Test
    fun `动图 zip 走脚本且 mime 为 zip`() = runBlocking {
        settings.singleFolder = true
        enableScript()
        val evaluator = RecordingEvaluator(result = "ugoira_custom.zip")
        val repo = DownloadRepository(
            saver = TempDirIllustSaver(tempDir),
            settingsRepository = settings,
            nameEvaluator = evaluator,
        )

        repo.saveUgoiraZip(
            illust = illust(),
            bytes = byteArrayOf(1, 2, 3),
            zipUrl = "https://i.pximg.net/ugoira/123456.zip",
        )

        assertEquals(listOf("zip"), evaluator.mimes, "动图压缩包 mime 必须为不带点的 zip")
        val saved = tempDir.walkTopDown().firstOrNull { it.isFile && it.name == "ugoira_custom.zip" }
        assertTrue(saved != null, "脚本返回的文件名必须用于落盘")
    }

    @Test
    fun `动图脚本返回空时回落默认 ugoira 文件名`() = runBlocking {
        settings.singleFolder = true
        enableScript()
        val repo = DownloadRepository(
            saver = TempDirIllustSaver(tempDir),
            settingsRepository = settings,
            nameEvaluator = RecordingEvaluator(result = ""),
        )

        repo.saveUgoiraZip(
            illust = illust(),
            bytes = byteArrayOf(1, 2, 3),
            zipUrl = "https://i.pximg.net/ugoira/123456.zip",
        )

        val saved = tempDir.walkTopDown().firstOrNull { it.isFile && it.name == "123456_ugoira.zip" }
        assertTrue(saved != null, "脚本返回空时必须回落既有 ugoira 文件名")
    }
}
