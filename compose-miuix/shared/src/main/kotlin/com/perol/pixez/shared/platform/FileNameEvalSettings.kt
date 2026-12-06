package com.perol.pixez.shared.platform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustTag
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.MetaPage
import com.perol.pixez.shared.data.model.MetaPageImageUrls
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel

/**
 * 脚本文件名的开关语义（纯判定，无 IO，便于单测）。
 */
object FileNameEvalPolicy {

    /** 只有开关打开且脚本非空才执行脚本。 */
    fun scriptActive(fileNameEval: Boolean, nameEval: String): Boolean =
        fileNameEval && nameEval.isNotBlank()

    /** 开关打开但脚本为空：需要把开关自愈复位为 false。 */
    fun requiresSelfHeal(fileNameEval: Boolean, nameEval: String): Boolean =
        fileNameEval && nameEval.isBlank()

    /**
     * 接受脚本返回值：null / 空白一律视为「回落模板」。
     *
     * 非空返回值原样作为最终文件名（含扩展名）：不追加扩展名、不过滤非法字符，
     * 与上游 Flutter 版一致。
     */
    fun acceptScriptResult(raw: String?): String? = raw?.takeIf { it.isNotBlank() }
}

/** 试跑结果。 */
sealed interface FileNameEvalTrialResult {
    /** 脚本返回了非空文件名。 */
    data class Success(val fileName: String) : FileNameEvalTrialResult

    /** 脚本返回空 / null（保存时必须拒绝）。 */
    data object EmptyResult : FileNameEvalTrialResult

    /** 引擎执行失败（异常 / 不可用）。 */
    data class EngineFailure(val message: String?) : FileNameEvalTrialResult
}

/** 保存结果。 */
sealed interface FileNameEvalSaveResult {
    /** 已写入设置；[enabled] 为实际落盘值（脚本为空时自愈为 false）。 */
    data class Saved(val enabled: Boolean, val script: String) : FileNameEvalSaveResult

    /** 试跑结果为空：拒绝保存，设置保持原值。 */
    data object RejectedEmptyResult : FileNameEvalSaveResult

    /** 引擎失败：拒绝保存，设置保持原值。 */
    data class RejectedEngineFailure(val message: String?) : FileNameEvalSaveResult
}

/**
 * 脚本文件名的试跑与保存校验（设置区块组件与单测共用）。
 */
object FileNameEvalSettings {

    /** 试跑使用的分页序号与扩展名（不带前导点）。 */
    const val SAMPLE_INDEX: Int = 0
    const val SAMPLE_MIME: String = "jpg"

    /** 试跑用的样例作品 JSON（含 metaPages / meta_pages 两种写法）。 */
    val sampleIllustJson: String = IllustEvalPayload.of(sampleIllust())

    /**
     * 试跑：不写任何设置，只返回脚本对样例作品的求值结果。
     */
    suspend fun trial(
        evaluator: JsNameEvaluator,
        script: String,
        illustJson: String = sampleIllustJson,
        index: Int = SAMPLE_INDEX,
        mime: String = SAMPLE_MIME,
    ): FileNameEvalTrialResult {
        if (script.isBlank()) return FileNameEvalTrialResult.EmptyResult
        val outcome = suspendRunCatchingNonCancel { evaluator.eval(illustJson, script, index, mime) }
        outcome.exceptionOrNull()?.let { return FileNameEvalTrialResult.EngineFailure(it.message) }
        val accepted = FileNameEvalPolicy.acceptScriptResult(outcome.getOrNull())
        return if (accepted == null) {
            FileNameEvalTrialResult.EmptyResult
        } else {
            FileNameEvalTrialResult.Success(accepted)
        }
    }

    /**
     * 保存前试跑校验：
     * - 关闭开关：直接落盘（脚本不执行），开关恒为 false；
     * - 开启但脚本为空：自愈，开关落盘为 false；
     * - 开启且脚本非空：先试跑，结果为空或引擎失败时**不写入任何设置**。
     */
    suspend fun validateAndSave(
        settings: SettingsRepository,
        evaluator: JsNameEvaluator,
        enabled: Boolean,
        script: String,
        illustJson: String = sampleIllustJson,
    ): FileNameEvalSaveResult {
        val trimmed = script.trim()
        if (!enabled || trimmed.isBlank()) {
            settings.nameEval = trimmed
            settings.fileNameEval = false
            return FileNameEvalSaveResult.Saved(enabled = false, script = trimmed)
        }
        return when (val result = trial(evaluator, trimmed, illustJson)) {
            is FileNameEvalTrialResult.Success -> {
                settings.nameEval = trimmed
                settings.fileNameEval = true
                FileNameEvalSaveResult.Saved(enabled = true, script = trimmed)
            }
            FileNameEvalTrialResult.EmptyResult -> FileNameEvalSaveResult.RejectedEmptyResult
            is FileNameEvalTrialResult.EngineFailure ->
                FileNameEvalSaveResult.RejectedEngineFailure(result.message)
        }
    }

    /** 试跑样例作品：两页、含标签与作者，字段覆盖契约点名的取值路径。 */
    fun sampleIllust(): Illust = Illust(
        id = 12345678L,
        title = "Sample Artwork",
        type = "illust",
        imageUrls = ImageUrls(
            squareMedium = "https://i.pximg.net/c/360x360/img-master/sample_square.jpg",
            medium = "https://i.pximg.net/c/540x540/img-master/sample_medium.jpg",
            large = "https://i.pximg.net/c/1200x1200/img-master/sample_large.jpg",
        ),
        caption = "sample caption",
        restrict = 0,
        user = IllustUser(
            id = 87654321L,
            name = "SampleArtist",
            account = "sample_artist",
            profileImageUrls = IllustProfileImageUrls(medium = "https://i.pximg.net/user_profile.jpg"),
            isFollowed = false,
        ),
        tags = listOf(
            IllustTag(name = "sample"),
            IllustTag(name = "original", translatedName = "オリジナル"),
        ),
        createDate = "2026-01-01T00:00:00+09:00",
        pageCount = 2,
        width = 1920,
        height = 1080,
        sanityLevel = 2,
        xRestrict = 0,
        metaPages = listOf(
            MetaPage(
                imageUrls = MetaPageImageUrls(
                    squareMedium = "https://i.pximg.net/c/360x360/img-master/sample_p0_square.jpg",
                    medium = "https://i.pximg.net/c/540x540/img-master/sample_p0_medium.jpg",
                    large = "https://i.pximg.net/c/1200x1200/img-master/sample_p0_large.jpg",
                    original = "https://i.pximg.net/img-original/img/12345678_p0.jpg",
                ),
            ),
            MetaPage(
                imageUrls = MetaPageImageUrls(
                    squareMedium = "https://i.pximg.net/c/360x360/img-master/sample_p1_square.jpg",
                    medium = "https://i.pximg.net/c/540x540/img-master/sample_p1_medium.jpg",
                    large = "https://i.pximg.net/c/1200x1200/img-master/sample_p1_large.jpg",
                    original = "https://i.pximg.net/img-original/img/12345678_p1.png",
                ),
            ),
        ),
        totalView = 100,
        totalBookmarks = 50,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        illustAIType = 1,
        illustBookStyle = 0,
    )
}

/**
 * 区块文案。
 *
 * 默认值全部复用现有 i18n key（不新增 key）；调用方可整体覆盖，等后续补齐专用 key 后
 * 只需替换这一份映射，无需改动组件签名与状态机。
 */
data class FileNameEvalLabels(
    val sectionTitle: String,
    val switchTitle: String,
    val switchSummary: String?,
    val scriptLabel: String,
    val trialAction: String,
    val saveAction: String,
    val emptyResultError: String,
    val engineError: String,
)

/** 区块可见状态（两套皮肤共用；文案由各皮肤按本地化映射）。 */
sealed interface FileNameEvalStatus {
    data object Idle : FileNameEvalStatus
    data class TrialSuccess(val fileName: String) : FileNameEvalStatus
    data object TrialEmpty : FileNameEvalStatus
    data class TrialEngineFailure(val message: String?) : FileNameEvalStatus
    data class Saved(val enabled: Boolean) : FileNameEvalStatus
    data object SaveRejectedEmpty : FileNameEvalStatus
    data class SaveRejectedEngineFailure(val message: String?) : FileNameEvalStatus
}

/**
 * 脚本文件名设置区块的状态机：开关、脚本文本、试跑与保存校验的编排。
 *
 * MIUIX 与 COUI 两套皮肤共用同一份编排，只在渲染层各自取文案与控件，
 * 保证两侧「试跑为空则不写设置」「脚本为空自愈复位」语义完全一致。
 */
class FileNameEvalController(
    private val settings: SettingsRepository,
    private val evaluator: JsNameEvaluator,
) {
    private var enabledState by mutableStateOf(settings.fileNameEval)
    private var statusState by mutableStateOf<FileNameEvalStatus>(FileNameEvalStatus.Idle)

    /** 当前开关（本地态；落盘结果见 [save]）。 */
    val enabled: Boolean get() = enabledState

    /** 脚本编辑框文本；未通过校验时不会落盘。 */
    var script by mutableStateOf(settings.nameEval)

    /** 当前可见状态（试跑结果 / 保存结果）。 */
    val status: FileNameEvalStatus get() = statusState

    /** 持久化状态自愈：开关打开但脚本为空时把开关复位为 false。 */
    fun selfHealIfNeeded() {
        if (FileNameEvalPolicy.requiresSelfHeal(settings.fileNameEval, settings.nameEval)) {
            settings.fileNameEval = false
            enabledState = false
        }
    }

    /** 仅更新本地开关；落盘统一走 [save]。 */
    fun setEnabled(value: Boolean) {
        enabledState = value
    }

    /** 试跑当前脚本，不写任何设置。 */
    suspend fun runTrial(): FileNameEvalTrialResult {
        val result = FileNameEvalSettings.trial(evaluator, script)
        statusState = when (result) {
            is FileNameEvalTrialResult.Success -> FileNameEvalStatus.TrialSuccess(result.fileName)
            FileNameEvalTrialResult.EmptyResult -> FileNameEvalStatus.TrialEmpty
            is FileNameEvalTrialResult.EngineFailure ->
                FileNameEvalStatus.TrialEngineFailure(result.message)
        }
        return result
    }

    /** 保存前试跑校验；被拒绝时设置保持原值，本地开关回滚到已落盘值。 */
    suspend fun save(): FileNameEvalSaveResult {
        val result = FileNameEvalSettings.validateAndSave(settings, evaluator, enabledState, script)
        statusState = when (result) {
            is FileNameEvalSaveResult.Saved -> {
                enabledState = result.enabled
                script = result.script
                FileNameEvalStatus.Saved(result.enabled)
            }
            FileNameEvalSaveResult.RejectedEmptyResult -> {
                enabledState = settings.fileNameEval
                FileNameEvalStatus.SaveRejectedEmpty
            }
            is FileNameEvalSaveResult.RejectedEngineFailure -> {
                enabledState = settings.fileNameEval
                FileNameEvalStatus.SaveRejectedEngineFailure(result.message)
            }
        }
        return result
    }
}
