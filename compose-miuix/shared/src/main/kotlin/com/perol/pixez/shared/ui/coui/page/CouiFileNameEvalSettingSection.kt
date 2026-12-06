package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.FileNameEvalController
import com.perol.pixez.shared.platform.FileNameEvalLabels
import com.perol.pixez.shared.platform.FileNameEvalStatus
import com.perol.pixez.shared.platform.JsNameEvaluator
import com.perol.pixez.shared.platform.WebViewJsNameEvaluator
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.coui.component.CouiTextAction
import com.perol.pixez.shared.ui.coui.component.CouiTextInput
import com.perol.pixez.shared.ui.coui.core.CouiRowDivider
import com.perol.pixez.shared.ui.coui.core.CouiToggleRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.screens.defaultFileNameEvalLabels
import kotlinx.coroutines.launch

/**
 * 脚本文件名设置区块（COUI 皮肤）：开关 + 脚本多行输入 + 试跑 + 保存 + 结果/错误提示。
 *
 * 状态与校验统一走 [FileNameEvalController]，与另一套皮肤共用同一份编排：
 * - 开关打开且脚本非空才执行脚本；
 * - 保存前先试跑，结果为空或引擎失败时**不写入设置**并提示错误；
 * - 脚本为空时开关自愈复位为 false。
 *
 * @param settingsRepository 默认取 [LocalSettingsRepository]；可显式注入。
 * @param evaluator 默认走 [WebViewJsNameEvaluator]（主线程 WebView）；可注入替身。
 * @param labels 默认复用现有 i18n key；补齐专用 key 后可整体覆盖。
 */
@Composable
internal fun CouiFileNameEvalSettingSection(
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

    CouiSettingSection(title = text.sectionTitle) {
        CouiToggleRow(
            title = text.switchTitle,
            summary = text.switchSummary,
            checked = controller.enabled,
            onCheckedChange = { checked ->
                controller.setEnabled(checked)
                scope.launch { controller.save() }
            },
            modifier = modifier,
        )
        CouiRowDivider()
        CouiTextInput(
            value = controller.script,
            onValueChange = { controller.script = it },
            singleLine = false,
            maxLines = 10,
            minHeight = 96.dp,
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
            CouiTextAction(
                text = text.trialAction,
                onClick = { scope.launch { controller.runTrial() } },
            )
            CouiTextAction(
                text = text.saveAction,
                onClick = { scope.launch { controller.save() } },
            )
        }
        if (statusText != null) {
            Text(
                text = statusText,
                kind = CouiTextKind.ItemSummary,
                color = if (isError) {
                    CouiDialogDefaults.colors(CouiTheme.isDark).destructive
                } else {
                    CouiTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
