package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.mirrorInRtl
import com.perol.pixez.shared.ui.navigation.animation.ProvideTransitionViewportScope
import com.perol.pixez.shared.ui.navigation.animation.transitionBottomBarOccluder
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 页面和玻璃顶栏共用滚动状态。只有内容区录制到 [backdrop]，避免顶栏采样自身。
 */
@Composable
fun BlurTopBarScaffold(
    title: String,
    backdrop: LayerBackdrop?,
    scrollBehavior: ScrollBehavior?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val strings = LocalStrings.current
    ProvideTransitionViewportScope {
        CompositionLocalProvider(LocalBackdrop provides backdrop) {
            Scaffold(
                modifier = modifier,
                topBar = {
                    GlassTopAppBar(
                        title = title,
                        modifier = Modifier.transitionTopBarOccluder(),
                        backdrop = backdrop,
                        progressiveBlur = backdrop != null,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = {
                            if (onBack != null) {
                                GlassIconButton(onClick = onBack) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                        contentDescription = strings.back,
                                        modifier = Modifier.mirrorInRtl(),
                                    )
                                }
                            }
                        },
                        actions = actions,
                    )
                },
                bottomBar = {
                    Box(modifier = Modifier.transitionBottomBarOccluder()) {
                        bottomBar()
                    }
                },
                content = content,
            )
        }
    }
}
