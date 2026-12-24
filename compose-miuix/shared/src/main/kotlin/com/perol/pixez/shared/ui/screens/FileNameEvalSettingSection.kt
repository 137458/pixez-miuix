package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.FileNameEvalController
import com.perol.pixez.shared.platform.FileNameEvalLabels
import com.perol.pixez.shared.platform.FileNameEvalStatus
import com.perol.pixez.shared.platform.JsNameEvaluator
import com.perol.pixez.shared.platform.WebViewJsNameEvaluator
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.i18n.LocalStrings
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 脚本文件名设置区块（MIUIX 皮肤）：开关 + 脚本多行输入 + 试跑 + 保存 + 结果/错误提示。
 *
 * 状态与校验统一走 [FileNameEvalController]：
 * - 开关打开且脚本非空才执行脚本；
 * - 保存前先试跑，结果为空或引擎失败时**不写入设置**并提示错误；
 * - 脚本为空时开关自愈复位为 false。
 *
 * @param settingsRepository 默认取 [LocalSettingsRepository]；单测/预览可显式注入。
 * @param evaluator 默认走 [WebViewJsNameEvaluator]（主线程 WebView）；可注入替身。
 * @param labels 默认取脚本文件名的专用 i18n key；可整体覆盖。
 */
@Composable
fun FileNameEvalSettingSection(
    modifier: Modifier = Modifier,
    settingsRepository: SettingsRepository? = null,
    evaluator: JsNameEvaluator? = null,
    labels: FileNameEvalLabels? = null,
) {
    val settings = settingsRepository ?: LocalSettingsRepository.current
    val engine = evaluator ?: WebViewJsNameEvaluator
    val strings = LocalStrings.current
    val text = labels ?: defaultFileNameEvalLabels(strings)
    val controller = remember(settings, engine) { FileNameEvalController(settings, engine) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(controller) { controller.selfHealIfNeeded() }

    val status = controller.status
    val isError = status is FileNameEvalStatus.TrialEmpty ||
        status is FileNameEvalStatus.TrialEngineFailure ||
        status is FileNameEvalStatus.SaveRejectedEmpty ||
        status is FileNameEvalStatus.SaveRejectedEngineFailure
    val statusText = when (status) {
        FileNameEvalStatus.Idle, is FileNameEvalStatus.Saved -> null
        is FileNameEvalStatus.TrialSuccess -> status.fileName
        FileNameEvalStatus.TrialEmpty, FileNameEvalStatus.SaveRejectedEmpty -> text.emptyResultError
        is FileNameEvalStatus.TrialEngineFailure -> text.engineError
        is FileNameEvalStatus.SaveRejectedEngineFailure -> text.engineError
    }

    val scriptState = rememberTextFieldState(initialText = controller.script)
    LaunchedEffect(controller.script) {
        if (scriptState.text.toString() != controller.script) {
            scriptState.setTextAndPlaceCursorAtEnd(controller.script)
        }
    }
    LaunchedEffect(scriptState) {
        snapshotFlow { scriptState.text.toString() }.collect { next ->
            if (controller.script != next) {
                controller.script = next
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SmallTitle(text = text.sectionTitle)
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            SwitchPreference(
                title = text.switchTitle,
                summary = text.switchSummary,
                checked = controller.enabled,
                onCheckedChange = { checked ->
                    controller.setEnabled(checked)
                    scope.launch { controller.save() }
                },
            )
            TextField(
                state = scriptState,
                label = text.scriptLabel,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = text.trialAction,
                    onClick = { scope.launch { controller.runTrial() } },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = text.saveAction,
                    onClick = { scope.launch { controller.save() } },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            if (statusText != null) {
                Text(
                    text = statusText,
                    color = if (isError) {
                        MiuixTheme.colorScheme.error
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/**
 * 默认文案映射：使用脚本文件名的专用 i18n key，保存动作仍复用通用「确认」。
 */
internal fun defaultFileNameEvalLabels(strings: AppStrings): FileNameEvalLabels = FileNameEvalLabels(
    sectionTitle = strings.fileNameEvalTitle,
    switchTitle = strings.fileNameEvalTitle,
    switchSummary = strings.fileNameEvalSummary,
    scriptLabel = strings.nameEvalLabel,
    trialAction = strings.nameEvalTrial,
    saveAction = strings.confirm,
    emptyResultError = strings.nameEvalEmptyError,
    engineError = strings.nameEvalEngineError,
)
