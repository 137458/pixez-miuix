package com.perol.pixez.shared.platform

import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 脚本文件名开关语义、试跑与保存校验测试（引擎用替身，不触碰 WebView）。
 */
class FileNameEvalSettingsTest {

    private class RecordingEvaluator(
        private val result: String? = null,
        private val failure: Throwable? = null,
    ) : JsNameEvaluator {
        val scripts = mutableListOf<String>()
        val mimes = mutableListOf<String>()
        val indices = mutableListOf<Int>()
        val payloads = mutableListOf<String>()

        override suspend fun eval(illustJson: String, script: String, index: Int, mime: String): String? {
            payloads += illustJson
            scripts += script
            indices += index
            mimes += mime
            failure?.let { throw it }
            return result
        }
    }

    private fun settings(): SettingsRepository = SettingsRepository(InMemorySettings())

    @Test
    fun `开关与脚本的组合判定`() {
        assertTrue(FileNameEvalPolicy.scriptActive(true, "function eval(){}"))
        assertFalse(FileNameEvalPolicy.scriptActive(true, "   "), "脚本为空不得执行")
        assertFalse(FileNameEvalPolicy.scriptActive(false, "function eval(){}"), "开关关闭不得执行")

        assertTrue(FileNameEvalPolicy.requiresSelfHeal(true, ""))
        assertFalse(FileNameEvalPolicy.requiresSelfHeal(true, "function eval(){}"))
        assertFalse(FileNameEvalPolicy.requiresSelfHeal(false, ""))
    }

    @Test
    fun `脚本返回值仅在非空白时被接受`() {
        assertEquals("a.jpg", FileNameEvalPolicy.acceptScriptResult("a.jpg"))
        assertNull(FileNameEvalPolicy.acceptScriptResult(null))
        assertNull(FileNameEvalPolicy.acceptScriptResult(""))
        assertNull(FileNameEvalPolicy.acceptScriptResult("   "))
    }

    @Test
    fun `试跑成功时返回脚本文件名`() = runBlocking {
        val evaluator = RecordingEvaluator(result = "script_0.jpg")

        val result = FileNameEvalSettings.trial(evaluator, "function eval(){return 'script_0.jpg';}")

        val success = assertIs<FileNameEvalTrialResult.Success>(result)
        assertEquals("script_0.jpg", success.fileName)
        assertEquals(listOf(FileNameEvalSettings.SAMPLE_MIME), evaluator.mimes)
        assertEquals(listOf(FileNameEvalSettings.SAMPLE_INDEX), evaluator.indices)
        assertTrue(evaluator.payloads.single().contains("\"metaPages\""))
    }

    @Test
    fun `试跑结果为空或引擎失败时分别报告`() = runBlocking {
        assertIs<FileNameEvalTrialResult.EmptyResult>(
            FileNameEvalSettings.trial(RecordingEvaluator(result = null), "function eval(){}"),
        )
        assertIs<FileNameEvalTrialResult.EmptyResult>(
            FileNameEvalSettings.trial(RecordingEvaluator(result = "  "), "function eval(){}"),
        )
        assertIs<FileNameEvalTrialResult.EmptyResult>(
            FileNameEvalSettings.trial(RecordingEvaluator(), "   "),
            "空脚本不执行引擎，直接视为空结果",
        )

        val failure = FileNameEvalSettings.trial(
            RecordingEvaluator(failure = IllegalStateException("boom")),
            "function eval(){}",
        )
        val engineFailure = assertIs<FileNameEvalTrialResult.EngineFailure>(failure)
        assertEquals("boom", engineFailure.message)
    }

    @Test
    fun `保存通过试跑后写入脚本与开关`() = runBlocking {
        val settings = settings()
        val evaluator = RecordingEvaluator(result = "script_0.jpg")

        val result = FileNameEvalSettings.validateAndSave(
            settings = settings,
            evaluator = evaluator,
            enabled = true,
            script = "  function eval(){return 'script_0.jpg';}  ",
        )

        val saved = assertIs<FileNameEvalSaveResult.Saved>(result)
        assertTrue(saved.enabled)
        assertEquals("function eval(){return 'script_0.jpg';}", settings.nameEval, "脚本落盘前去除首尾空白")
        assertTrue(settings.fileNameEval)
    }

    @Test
    fun `试跑结果为空时拒绝保存且不写设置`() = runBlocking {
        val settings = settings().apply {
            nameEval = "old_script"
            fileNameEval = false
        }

        val result = FileNameEvalSettings.validateAndSave(
            settings = settings,
            evaluator = RecordingEvaluator(result = ""),
            enabled = true,
            script = "function eval(){return '';}",
        )

        assertIs<FileNameEvalSaveResult.RejectedEmptyResult>(result)
        assertEquals("old_script", settings.nameEval, "被拒绝时不得写入脚本")
        assertFalse(settings.fileNameEval, "被拒绝时不得打开开关")
    }

    @Test
    fun `引擎失败时拒绝保存且不写设置`() = runBlocking {
        val settings = settings().apply {
            nameEval = "old_script"
            fileNameEval = false
        }

        val result = FileNameEvalSettings.validateAndSave(
            settings = settings,
            evaluator = RecordingEvaluator(failure = IllegalStateException("boom")),
            enabled = true,
            script = "function eval(){}",
        )

        assertIs<FileNameEvalSaveResult.RejectedEngineFailure>(result)
        assertEquals("old_script", settings.nameEval)
        assertFalse(settings.fileNameEval)
    }

    @Test
    fun `开启但脚本为空时自愈复位开关`() = runBlocking {
        val settings = settings().apply { fileNameEval = true }
        val evaluator = RecordingEvaluator(result = "never.jpg")

        val result = FileNameEvalSettings.validateAndSave(
            settings = settings,
            evaluator = evaluator,
            enabled = true,
            script = "   ",
        )

        val saved = assertIs<FileNameEvalSaveResult.Saved>(result)
        assertFalse(saved.enabled, "脚本为空时开关必须自愈为 false")
        assertFalse(settings.fileNameEval)
        assertEquals("", settings.nameEval)
        assertTrue(evaluator.scripts.isEmpty(), "自愈路径不得执行引擎")
    }

    @Test
    fun `关闭开关时直接落盘且不执行引擎`() = runBlocking {
        val settings = settings()
        val evaluator = RecordingEvaluator(result = "never.jpg")

        val result = FileNameEvalSettings.validateAndSave(
            settings = settings,
            evaluator = evaluator,
            enabled = false,
            script = "function eval(){}",
        )

        val saved = assertIs<FileNameEvalSaveResult.Saved>(result)
        assertFalse(saved.enabled)
        assertFalse(settings.fileNameEval)
        assertEquals("function eval(){}", settings.nameEval, "关闭时脚本仍应保存，便于再次开启")
        assertTrue(evaluator.scripts.isEmpty(), "关闭开关不得执行引擎")
    }

    @Test
    fun `控制器首帧自愈并回滚被拒绝的开关`() = runBlocking {
        val settings = settings().apply {
            fileNameEval = true
            nameEval = ""
        }
        val controller = FileNameEvalController(settings, RecordingEvaluator(result = null))

        controller.selfHealIfNeeded()
        assertFalse(settings.fileNameEval, "持久化开关必须自愈复位")
        assertFalse(controller.enabled, "本地开关必须同步复位")

        controller.script = "function eval(){return '';}"
        controller.setEnabled(true)
        val result = controller.save()

        assertIs<FileNameEvalSaveResult.RejectedEmptyResult>(result)
        assertIs<FileNameEvalStatus.SaveRejectedEmpty>(controller.status)
        assertFalse(controller.enabled, "被拒绝时本地开关回滚到已落盘值")
        assertEquals("", settings.nameEval, "被拒绝时不得写入脚本")
    }

    @Test
    fun `控制器试跑成功后状态携带文件名`() = runBlocking {
        val settings = settings()
        val controller = FileNameEvalController(settings, RecordingEvaluator(result = "script_0.jpg"))

        controller.script = "function eval(){return 'script_0.jpg';}"
        controller.runTrial()

        val status = assertIs<FileNameEvalStatus.TrialSuccess>(controller.status)
        assertEquals("script_0.jpg", status.fileName)
        assertEquals("", settings.nameEval, "试跑不得写设置")
    }
}
