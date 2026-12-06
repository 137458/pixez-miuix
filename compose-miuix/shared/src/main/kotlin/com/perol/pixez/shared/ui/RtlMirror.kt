package com.perol.pixez.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * RTL 布局下镜像方向性图标。
 *
 * MIUIX 库内组件（ArrowPreference / SliderPreference / BreadcrumbBar 等）自带 RtlFlipModifier 会自行镜像，
 * 但直接取用的 MiuixIcons.* 图标不会；RootContent 已按语言全局 provide [LocalLayoutDirection]，
 * 故此处按当前布局方向水平翻转。
 *
 * 当前 Compose 版本（ui 1.13.0-alpha02）的 androidx.compose.ui.draw 没有 mirror 修饰符，
 * 用 graphicsLayer 的 scaleX 等价实现。
 */
@Composable
fun Modifier.mirrorInRtl(): Modifier =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        this.graphicsLayer { scaleX = -1f }
    } else {
        this
    }
