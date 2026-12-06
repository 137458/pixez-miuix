// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.effect.LiquidRefractionLevel
import com.perol.pixez.shared.ui.i18n.LocalStrings
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 液态折射强度设置区块（MIUIX 皮肤）：5 档滑杆（0 弱 / 1 标准 / 2 强 / 3 超强 / 4 极致）。
 *
 * 档位 → 渲染参数的映射统一走 [LiquidRefractionLevel]，本区块只负责读写设置：
 * - 拖动中只更新本地预览值，抬手（onValueChangeFinished）才写回 [SettingsRepository.liquidRefractionLevel]，
 *   与布局设置页阈值滑杆的写入时机一致（每帧写设置会放大磁盘写入）；
 * - 写入后 changeVersion 自增，悬浮底栏订阅该版本号即时按新档位重算折射 / Blur 兜底参数。
 *
 * @param settingsRepository 默认取 [LocalSettingsRepository]；单测/预览可显式注入。
 */
@Composable
fun LiquidRefractionSettingSection(
    modifier: Modifier = Modifier,
    settingsRepository: SettingsRepository? = null,
) {
    val settings = settingsRepository ?: LocalSettingsRepository.current
    val strings = LocalStrings.current
    val changeVersion = settings.changeVersion.collectAsState().value
    var sliderValue by remember(changeVersion) {
        mutableFloatStateOf(LiquidRefractionLevel.coerceLevel(settings.liquidRefractionLevel).toFloat())
    }
    val level = LiquidRefractionLevel.coerceLevel(sliderValue.roundToInt())

    Column(modifier = modifier.fillMaxWidth()) {
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            SliderPreference(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                title = strings.liquidRefractionLevel,
                valueText = null,
                endActions = {
                    Text(
                        text = strings.unitDp.format(LiquidRefractionLevel.refractionRadiusDp(level).toInt()),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                },
                valueRange = LiquidRefractionLevel.MIN_LEVEL.toFloat()..LiquidRefractionLevel.MAX_LEVEL.toFloat(),
                onValueChangeFinished = { settings.liquidRefractionLevel = level },
            )
        }
    }
}
