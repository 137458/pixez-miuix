package com.perol.pixez.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.libs.liquid.lens
import com.perol.pixez.shared.ui.libs.liquid.vibrancy
import com.perol.pixez.shared.ui.theme.LocalAppExtraColors

private val ToastHighlightLight = EdgeStroke(
    width = 0.8.dp,
    bevel = 2.0.dp,
    color = Color.White.copy(alpha = 0.15f),
    primary = EdgeLightSource(
        x = 0.5f,
        y = -0.2f,
        z = -0.15f,
        color = Color.White,
        intensity = 0.6f,
    ),
    secondary = EdgeLightSource(
        x = 0.5f,
        y = 0.8f,
        z = -0.4f,
        color = Color.White,
        intensity = 0.25f,
    ),
    peak = EdgePeak.Axial,
)

private val ToastHighlightDark = EdgeStroke(
    width = 0.8.dp,
    bevel = 1.8.dp,
    color = Color.White.copy(alpha = 0.18f),
    primary = EdgeLightSource(
        x = 0.5f,
        y = -0.15f,
        z = -0.1f,
        color = Color.White,
        intensity = 0.7f,
    ),
    secondary = EdgeLightSource(
        x = 0.5f,
        y = 0.8f,
        z = -0.4f,
        color = Color.White,
        intensity = 0.3f,
    ),
    peak = EdgePeak.Axial,
)

/**
 * Toast 提示消息类型。
 */
enum class ToastType {
    Normal,
    Success,
    Error,
}

/**
 * 结构化 Toast 数据载荷。
 *
 * @property seq 同文案重复触发的序号。连续两次相同文案（如连点两次「已复制」）时，
 * 仅靠 [message] 无法与上一次区分，结构相等会让状态写入被 Compose 判定为无变化，
 * 第二条提示被整条吞掉；由注入方递增本字段即可保证每次触发都可观察。
 */
data class ToastData(
    val message: String,
    val type: ToastType = ToastType.Normal,
    val seq: Int = 0,
)

/**
 * 全局 Toast 通道：由 UI 根层注入唯一实现，页面与组件调用即可显示提示，
 * 无需各自持有状态并挂载 [ToastMessage] 实例。
 */
val LocalToastSink = staticCompositionLocalOf<(ToastData) -> Unit> { {} }

/**
 * 现代液态玻璃灵动胶囊 Toast 提示。
 *
 * 采用弹性物理动效与液态玻璃材质（SDF 折射、高光与平滑降级），提供通透灵动的瞬时状态反馈。
 *
 * @param message 提示文本，为 null 或空字符串时不显示
 * @param modifier 外部修饰符
 * @param type 提示类型（成功、错误、普通），不传时按 [ToastType.Normal] 渲染
 * @param durationMillis 显示时长，默认 2 秒
 * @param backdrop 可选的背景采样 Backdrop，若提供则渲染物理透镜折射
 * @param onDismiss 提示消失后的回调，用于清空外部状态
 */

// Toast 出入场物理参数（HyperOS 弹性曲线，组件内独立调参值）。
private const val TOAST_FADE_ENTER_DAMPING = 0.8f
private const val TOAST_SCALE_ENTER_DAMPING = 0.65f
private const val TOAST_SLIDE_ENTER_DAMPING = 0.7f
private const val TOAST_ENTER_STIFFNESS = 380f
private const val TOAST_FADE_EXIT_DAMPING = 0.9f
private const val TOAST_SCALE_EXIT_DAMPING = 0.9f

@Composable
fun ToastMessage(
    message: String?,
    modifier: Modifier = Modifier,
    type: ToastType? = null,
    durationMillis: Long = 2000L,
    backdrop: Backdrop? = null,
    onDismiss: () -> Unit = {},
) {
    ToastSurface(
        message = message,
        eventKey = message,
        modifier = modifier,
        type = type,
        durationMillis = durationMillis,
        backdrop = backdrop,
        onDismiss = onDismiss,
    )
}

/**
 * Toast 渲染内核：两个公开重载共用同一套动效与布局。
 *
 * @param eventKey 触发标识，与文案共同作为重启计时器的键，使相同文案的重复触发依然可见
 */
@Composable
private fun ToastSurface(
    message: String?,
    eventKey: Any?,
    modifier: Modifier = Modifier,
    type: ToastType? = null,
    durationMillis: Long = 2000L,
    backdrop: Backdrop? = null,
    onDismiss: () -> Unit = {},
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(message, eventKey) {
        if (!message.isNullOrBlank()) {
            visible = true
            delay(durationMillis)
            visible = false
            onDismiss()
        } else {
            visible = false
        }
    }

    // I-26：明暗信号改由主题令牌层提供，与底色/前景同源
    val extra = LocalAppExtraColors.current
    val isDark = extra.isDark
    val cornerRadius = 24.dp
    val shape = remember(cornerRadius) { SquircleShape(cornerRadius) }
    val glassStrokeShape = remember(cornerRadius) { GlassShape(cornerRadius) }
    val effectiveType = type ?: ToastType.Normal

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(spring(dampingRatio = TOAST_FADE_ENTER_DAMPING)) +
                scaleIn(
                    animationSpec = spring(dampingRatio = TOAST_SCALE_ENTER_DAMPING, stiffness = TOAST_ENTER_STIFFNESS),
                    initialScale = 0.85f,
                ) +
                slideInVertically(
                    animationSpec = spring(dampingRatio = TOAST_SLIDE_ENTER_DAMPING, stiffness = TOAST_ENTER_STIFFNESS),
                    initialOffsetY = { it / 3 },
                ),
            exit = fadeOut(spring(dampingRatio = TOAST_FADE_EXIT_DAMPING)) +
                scaleOut(
                    animationSpec = spring(dampingRatio = TOAST_SCALE_EXIT_DAMPING),
                    targetScale = 0.90f,
                ) +
                slideOutVertically(
                    animationSpec = spring(dampingRatio = TOAST_SCALE_EXIT_DAMPING),
                    targetOffsetY = { it / 4 },
                ),
        ) {
            val containerModifier = if (backdrop != null && isRuntimeShaderSupported()) {
                Modifier
                    .padding(horizontal = 32.dp, vertical = 56.dp)
                    .squircleClip(cornerRadius)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            padding = maxOf(padding, 30.dp.toPx())
                            vibrancy()
                            blur(18.dp.toPx(), 18.dp.toPx())
                            lens(
                                refractionHeight = 16.dp.toPx(),
                                refractionAmount = 2.4.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = 0.12f,
                            )
                        },
                        onDrawFront = {
                            drawEdgeStroke(
                                shape = glassStrokeShape,
                                stroke = if (isDark) ToastHighlightDark else ToastHighlightLight,
                                alpha = if (isDark) 0.9f else 0.85f,
                            )
                        },
                        onDrawSurface = {
                            drawRect(
                                color = if (isDark) {
                                    Color.Black.copy(alpha = 0.55f)
                                } else {
                                    Color.White.copy(alpha = 0.65f)
                                },
                            )
                        },
                    )
                    .squircleBorder(
                        width = 0.6.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.5f),
                        cornerRadius = cornerRadius,
                    )
            } else {
                Modifier
                    .padding(horizontal = 32.dp, vertical = 56.dp)
                    .dropShadow(
                        shape = shape,
                        shadow = Shadow(
                            radius = 16.dp,
                            color = Color.Black,
                            alpha = 0.25f,
                        ),
                    )
                    .background(
                        color = extra.toastSurface,
                        shape = shape,
                    )
                    .squircleBorder(
                        width = 0.5.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f),
                        cornerRadius = cornerRadius,
                    )
            }

            Box(
                modifier = containerModifier
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (effectiveType) {
                        ToastType.Success -> {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                        }
                        ToastType.Error -> {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Report),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.error,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                        }
                        ToastType.Normal -> {}
                    }

                    Text(
                        text = message ?: "",
                        style = MiuixTheme.textStyles.body2,
                        color = when (effectiveType) {
                            ToastType.Error -> extra.toastErrorTextOverride ?: MiuixTheme.colorScheme.error
                            else -> extra.onToastSurface
                        },
                    )
                }
            }
        }
    }
}

/**
 * 结构化 [ToastData] 驱动的重载组件。
 */
@Composable
fun ToastMessage(
    toast: ToastData?,
    modifier: Modifier = Modifier,
    durationMillis: Long = 2000L,
    backdrop: Backdrop? = null,
    onDismiss: () -> Unit = {},
) {
    ToastSurface(
        message = toast?.message,
        eventKey = toast?.seq,
        modifier = modifier,
        type = toast?.type,
        durationMillis = durationMillis,
        backdrop = backdrop,
        onDismiss = onDismiss,
    )
}

