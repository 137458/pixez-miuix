package com.perol.pixez.shared.ui.skin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme as CouiKitTheme
import com.itos.coui.theme.CouiTypography
import com.perol.pixez.shared.ui.coui.core.CouiPageBackdropHolder
import com.perol.pixez.shared.ui.coui.core.LocalCouiFloatingBackdrop
import com.perol.pixez.shared.ui.coui.core.LocalCouiPageBackdropHolder
import com.perol.pixez.shared.ui.coui.component.shouldCreateCouiFloatingBackdrop
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 界面皮肤：同一套业务逻辑下的两套系统视觉。
 *
 * - [HYPEROS]：MIUIX 原生组件（默认）。
 * - [COLOROS]：COUI 原语（Android 皮肤切换）。
 */
enum class UiSkin(val storageIndex: Int) {
    HYPEROS(0),
    COLOROS(1),
    ;

    /**
     * 默认侧滑转场中底层页是否做视差位移（见 [com.perol.pixez.shared.ui.navigation.animation.miuixSeekableStackAnimation]）。
     *
     * 两套系统的侧滑语义不同：MIUIX 是「撑开」，底层页随进度左移 25% 并轻微淡出；
     * ColorOS 是「覆盖」，底层页原地不动、只叠暗色遮罩。
     *
     * COUI 皮肤下底层页常驻窗口级 Backdrop 采样源与瀑布流大图，整页位移会迫使每帧把整页
     * 重新合成进离屏层：实测「作品列表 -> 一级设置页」稳态帧时长 30ms（关掉后 20ms）、
     * 首帧 145ms（关掉后 100ms），位移幅度降到 8% 无改善，故按语义差异直接关闭。
     */
    val coverParallax: Boolean get() = this == HYPEROS

    companion object {
        fun fromIndex(index: Int): UiSkin = entries.firstOrNull { it.storageIndex == index } ?: HYPEROS
    }
}

/** 当前生效皮肤，由根组合在 [com.perol.pixez.shared.ui.navigation.RootContent] 下发。 */
val LocalUiSkin = compositionLocalOf { UiSkin.HYPEROS }

/**
 * COUI 皮肤宿主：开启时把 MIUIX 主题桥接成 ColorOS 色板，并注入 COUI 的页面实现。
 * 必须放在 MiuixTheme 内部调用，以保证 COUI 配色由当前 MIUIX 主题派生。
 *
 * 皮肤差异只在这一处登记：页面调用方只认 [LocalSkinPages]，不再关心当前是哪套皮肤。
 * 关闭时不提供实现，[LocalSkinPages] 保持 null，调用方自然走 MIUIX 原页面。
 *
 * @param dark 当前实际明暗，取自 AppThemeSpec.resolvedDark。COUI 组件的明暗分支（顶栏渐隐色、
 * 底栏选中色、弹层材质）全部以它为准，不允许组件内部再从底色亮度反推。
 */
@Composable
fun CouiSkinHost(
    enabled: Boolean,
    dark: Boolean,
    isAmoled: Boolean = false,
    useDynamicColor: Boolean = true,
    seedColor: Int = 0xFF0096FA.toInt(),
    useFloatingBottomBar: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val colors = MiuixTheme.colorScheme
    val textStyles = MiuixTheme.textStyles
    val colorScheme = remember(colors, dark, isAmoled, useDynamicColor, seedColor) {
        couiColorSchemeOf(
            colors = colors,
            isDark = dark,
            isAmoled = isAmoled,
            useDynamicColor = useDynamicColor,
            seedColor = seedColor,
        )
    }
    val typography = remember(textStyles) {
        CouiTypography(
            body = textStyles.body1,
            label = textStyles.footnote1,
            menuItem = textStyles.body2,
            chipLabelFontFamily = textStyles.body2.fontFamily,
            dialogTitleFontFamily = textStyles.title4.fontFamily,
            dialogMessageFontFamily = textStyles.body2.fontFamily,
            dialogButtonFontFamily = textStyles.body1.fontFamily,
            dialogInputFontFamily = textStyles.body1.fontFamily,
            dialogCounterFontFamily = textStyles.footnote1.fontFamily,
        )
    }
    // 浮动底栏的采样源：根层持有完整窗口源作为降级兜底；常规路径由可见一级页把自身正文采样层
    // 登记进 holder，底栏直接复用，避免整页再录制一层。
    val floatingBackdrop = if (shouldCreateCouiFloatingBackdrop(useFloatingBottomBar)) {
        rememberCouiBackdrop(diagnosticName = "coui-floating-bar")
    } else {
        null
    }
    val pageBackdropHolder = remember { CouiPageBackdropHolder() }
    // COUI alpha17 起全库统一模糊材质染色管道：开启动态取色且非 AMOLED 纯黑时，以当前 surface 为基准色做保亮度染色。
    val materialTint = if (useDynamicColor && !(dark && isAmoled)) colorScheme.surface else Color.Transparent
    CouiKitTheme(
        darkTheme = dark,
        colorScheme = colorScheme,
        typography = typography,
        materialTint = materialTint,
        content = {
            // 窗口级采样源：菜单与弹层材质采样「被它覆盖的整屏内容」，必须在根层登记一次。
            ProvideCouiMenuBackdrop(isolateContent = false) { windowSource ->
                Box(modifier = Modifier.fillMaxSize().then(windowSource)) {
                    CompositionLocalProvider(
                        LocalSkinPages provides CouiSkinPages,
                        LocalCouiFloatingBackdrop provides floatingBackdrop,
                        LocalCouiPageBackdropHolder provides pageBackdropHolder,
                        content = content,
                    )
                }
            }
        },
    )
}

/**
 * 卡片展开转场收缩落点的卡片底色：容器页从卡片内的行进入时，收缩末段用该色与来源行对齐。
 *
 * MIUIX 取 `surfaceContainer`（Card 默认底色）；COUI 取官方页面卡片色，避免灰卡落到白行跳色。
 */
@Composable
fun rememberCardExpandCollapsedCardColor(uiSkin: UiSkin): Color =
    if (uiSkin == UiSkin.COLOROS) {
        CouiKitTheme.colorScheme.card
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }

internal fun couiColorSchemeOf(
    colors: Colors,
    isDark: Boolean,
    isAmoled: Boolean = false,
    useDynamicColor: Boolean = true,
    seedColor: Int = 0xFF0096FA.toInt(),
): CouiColorScheme {
    val seed = if (useDynamicColor) null else Color(seedColor)
    val accentColor = seed ?: colors.primary
    val onAccentColor = seed?.let {
        if (it.luminance() > 0.5f) Color.Black else Color.White
    } ?: colors.onPrimary
    val accentOnSurfaceColor = seed?.let {
        if (isDark) lerp(it, Color.White, 0.25f) else it
    } ?: if (isDark) colors.onPrimaryVariant else colors.primary
    // 动态取色开启时不再强制纯黑：MIUIX 侧 ThemeController 的 Monet 分支直接由系统调色板派生色板，
    // 不读 darkColors（AMOLED 纯黑），此处与其对齐，两皮肤在「动态取色 + AMOLED」下表现一致。
    val amoledPureBlack = isDark && isAmoled && !useDynamicColor
    val backgroundColor = if (amoledPureBlack) Color.Black else colors.surface
    val cardColor = if (amoledPureBlack) Color(0xFF141414) else colors.surfaceContainer
    val menuSurfaceColor = if (amoledPureBlack) Color(0xFF1C1C1E) else colors.surfaceContainer
    val containerColor = when {
        amoledPureBlack -> Color(0xFF1F1F1F)
        isDark -> colors.surfaceContainerHighest
        else -> lerp(colors.surface, colors.surfaceContainerHigh, 0.55f)
    }
    return CouiColorScheme(
        accent = accentColor,
        onAccent = onAccentColor,
        surface = backgroundColor,
        container = containerColor,
        onSurface = colors.onSurface,
        onSurfaceVariant = colors.onSurfaceVariantSummary,
        outlineVariant = if (isDark) colors.dividerLine else colors.dividerLine.copy(alpha = 0.7f),
        accentOnSurface = accentOnSurfaceColor,
        menuSurface = menuSurfaceColor,
        checkboxAccent = accentColor,
        menuCheckboxAccent = accentOnSurfaceColor,
        background = backgroundColor,
        card = cardColor,
        controlAccentOverride = resolveCouiControlAccent(accentColor),
    )
}

private const val COUI_CONTROL_ACCENT_MAX_LUMINANCE = 0.36f
private const val COUI_CONTROL_ACCENT_TARGET_LUMINANCE = 0.28f

/**
 * 为白色前景的实底控件（底栏右圆钮、主弹窗按钮、Switch、Slider、RadioButton）计算对比度足够的强调色；
 * 当 Monet 深色主色或高亮度种子色过浅时按亮度阈值压暗，常规饱和色保持原值不变。
 */
internal fun resolveCouiControlAccent(accent: Color): Color {
    if (accent.luminance() <= COUI_CONTROL_ACCENT_MAX_LUMINANCE) return Color.Unspecified
    var low = 0f
    var high = 1f
    repeat(8) {
        val mid = (low + high) * 0.5f
        if (lerp(accent, Color.Black, mid).luminance() > COUI_CONTROL_ACCENT_TARGET_LUMINANCE) {
            low = mid
        } else {
            high = mid
        }
    }
    return lerp(accent, Color.Black, high)
}
