// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.slider.Slider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.effect.LiquidRefractionLevel
import com.perol.pixez.shared.ui.i18n.LocalStrings
import kotlin.math.roundToInt

/**
 * 液态折射强度设置区块（COUI 皮肤）：5 档滑杆（0 弱 / 1 标准 / 2 强 / 3 超强 / 4 极致）。
 *
 * 取值与回写口径与 MIUIX 版一致：
 * - 档位 → 渲染参数的映射统一走 [LiquidRefractionLevel]；
 * - 拖动中只更新本地预览值，抬手（onValueChangeFinished）才写回 [SettingsRepository.liquidRefractionLevel]；
 * - 写入后 changeVersion 自增，悬浮底栏订阅该版本号即时按新档位重算折射 / Blur 兜底参数。
 *
 * @param settingsRepository 默认取 [LocalSettingsRepository]；可显式注入。
 */
@Composable
fun CouiLiquidRefractionSettingSection(
    modifier: Modifier = Modifier,
    settingsRepository: SettingsRepository? = null,
) {
    val settings = settingsRepository ?: LocalSettingsRepository.current
    val strings = LocalStrings.current
    val scheme = CouiTheme.colorScheme
    val changeVersion = settings.changeVersion.collectAsState().value
    var sliderValue by remember(changeVersion) {
        mutableFloatStateOf(LiquidRefractionLevel.coerceLevel(settings.liquidRefractionLevel).toFloat())
    }
    val level = LiquidRefractionLevel.coerceLevel(sliderValue.roundToInt())

    CouiSettingSection(title = strings.liquidRefractionLevel) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = strings.unitDp.format(LiquidRefractionLevel.refractionRadiusDp(level).toInt()),
                    kind = CouiTextKind.ItemSummary,
                    color = scheme.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 库 Slider 的分工与 MIUIX 版一致：onValueChange 只更新本地预览，
            // onValueChangeFinished 在抬手/取消时触发，落盘只发生一次。
            Slider(
                modifier = Modifier.fillMaxWidth(),
                value = sliderValue,
                onValueChange = { sliderValue = it },
                valueRange = LiquidRefractionLevel.MIN_LEVEL.toFloat()..LiquidRefractionLevel.MAX_LEVEL.toFloat(),
                onValueChangeFinished = { settings.liquidRefractionLevel = level },
            )
        }
    }
}
