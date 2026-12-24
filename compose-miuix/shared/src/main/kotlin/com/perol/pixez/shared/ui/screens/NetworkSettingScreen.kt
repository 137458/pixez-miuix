package com.perol.pixez.shared.ui.screens

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.perol.pixez.shared.network.HttpEngineDefaults
import com.perol.pixez.shared.network.PixivHosts
import com.perol.pixez.shared.network.TrustedUrlPolicy
import com.perol.pixez.shared.ui.components.BlurTopBarScaffold
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop

import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.perol.pixez.shared.ui.components.blurBackdropSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.components.LocalToastSink
import com.perol.pixez.shared.ui.components.ToastData
import com.perol.pixez.shared.ui.components.ToastType
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.perol.pixez.shared.ui.AppConstants
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.foundation.background

/**
 * 网络设置页：提供 OAuth / API 服务网络模式切换与图片源选择。
 *
 * @param onBack 返回上一级页面。
 */
@Composable
fun NetworkSettingScreen(
    onBack: () -> Unit,
) {
    // 中-9：设置仓储统一经 CompositionLocal 注入（RootContent 根部 provide）。
    val settingsRepository = LocalSettingsRepository.current
    // 页面状态：从 SettingsRepository 读取当前网络设置。
    var oauthNetworkMode by remember { mutableStateOf(settingsRepository.oauthNetworkMode) }
    var apiNetworkMode by remember { mutableStateOf(settingsRepository.apiNetworkMode) }
    var pictureSource by remember { mutableStateOf(settingsRepository.pictureSource) }
    // 自定义图片源选中态：初始由仓库派生，进程重建后不会与仓库不符。
    var isCustomHostSelected by remember {
        mutableStateOf(
            settingsRepository.pictureSource != DEFAULT_IMAGE_HOST &&
                settingsRepository.pictureSource != MIRROR_IMAGE_HOST,
        )
    }
    // standard 模式只隐藏图片源 UI，已选 Host 保留；首次切到 standard 时提示一次。
    var standardNoticeShown by remember { mutableStateOf(false) }

    // 自定义 Host 输入框状态。
    val initialCustomHost = if (pictureSource == DEFAULT_IMAGE_HOST || pictureSource == MIRROR_IMAGE_HOST) {
        ""
    } else {
        pictureSource
    }
    val customHostState = rememberTextFieldState(initialText = initialCustomHost)
    LaunchedEffect(apiNetworkMode) {
        val nextHost = if (pictureSource == DEFAULT_IMAGE_HOST || pictureSource == MIRROR_IMAGE_HOST) {
            ""
        } else {
            pictureSource
        }
        if (customHostState.text.toString() != nextHost) {
            customHostState.edit { replace(0, length, nextHost) }
        }
    }

    val toastSink = LocalToastSink.current
    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current

    // 当前 API 网络模式是否允许选择图片源（standard 模式不显示）。
    val allowsImageSource = apiNetworkMode != NETWORK_MODE_STANDARD

    /**
     * 设置 OAuth 网络模式。
     */
    fun setOAuthNetworkMode(mode: String) {
        oauthNetworkMode = mode
        settingsRepository.oauthNetworkMode = mode
    }

    /**
     * 设置 API 服务网络模式；standard 模式只隐藏图片源 UI，已选图片源（含自定义 Host）保留。
     */
    fun setApiNetworkMode(mode: String) {
        apiNetworkMode = mode
        settingsRepository.apiNetworkMode = mode
        if (mode == NETWORK_MODE_STANDARD && !standardNoticeShown && isCustomHostSelected) {
            standardNoticeShown = true
            toastSink(ToastData(strings.pictureSourceKeptInStandard, ToastType.Normal))
        }
    }

    /**
     * 设置图片源为预设 Host。
     */
    fun setPresetPictureSource(host: String) {
        isCustomHostSelected = false
        pictureSource = host
        settingsRepository.pictureSource = host
        customHostState.clearText()
    }

    /**
     * 设置图片源为自定义 Host：先做基础校验，再以 [TrustedUrlPolicy.normalizeImageHost]
     * 的规范化结果为准，无法解析为合法 host 的写法一律拒绝写入。
     */
    fun setCustomPictureSource(host: String) {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) {
            toastSink(ToastData(strings.hostNotEmpty, ToastType.Error))
            return
        }
        if (trimmed.contains(" ")) {
            toastSink(ToastData(strings.hostNoSpace, ToastType.Error))
            return
        }
        val normalized = TrustedUrlPolicy.normalizeImageHost(trimmed)
        if (normalized == null) {
            toastSink(ToastData(strings.hostInvalidFormat, ToastType.Error))
            return
        }
        isCustomHostSelected = true
        pictureSource = normalized
        settingsRepository.pictureSource = normalized
    }

    // 网络模式选项数据：code -> (label, description)。
    val networkModes = listOf(
        Triple(HttpEngineDefaults.MODE_COMPAT, strings.networkModeCompat, strings.networkModeCompatSummary),
        Triple(HttpEngineDefaults.MODE_STANDARD, strings.networkModeStandard, strings.networkModeStandardSummary),
    )

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    BlurTopBarScaffold(
        modifier = Modifier.fillMaxSize(),
        title = strings.settingNetwork,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                contentPadding = paddingValues,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
            ) {
                item {
                    SmallTitle(text = strings.oauthNetworkMode)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        networkModes.forEach { (code, label, description) ->
                            RadioButtonPreference(
                                title = label,
                                summary = description,
                                selected = oauthNetworkMode == code,
                                onClick = { setOAuthNetworkMode(code) },
                            )
                        }
                    }
                }

                item {
                    SmallTitle(text = strings.apiNetworkMode)
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        networkModes.forEach { (code, label, description) ->
                            RadioButtonPreference(
                                title = label,
                                summary = description,
                                selected = apiNetworkMode == code,
                                onClick = { setApiNetworkMode(code) },
                            )
                        }
                    }
                }

                if (allowsImageSource) {
                    item {
                        // 自定义项摘要：优先展示正在输入的内容，未输入时展示已生效的自定义 Host。
                        val customHostSummary = customHostState.text.toString().ifBlank {
                            pictureSource
                                .takeIf { it != DEFAULT_IMAGE_HOST && it != MIRROR_IMAGE_HOST }
                                .orEmpty()
                        }
                        SmallTitle(text = strings.pictureSource)
                        top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            RadioButtonPreference(
                                title = DEFAULT_IMAGE_HOST,
                                summary = DEFAULT_IMAGE_HOST,
                                selected = pictureSource == DEFAULT_IMAGE_HOST,
                                onClick = { setPresetPictureSource(DEFAULT_IMAGE_HOST) },
                            )
                            RadioButtonPreference(
                                title = MIRROR_IMAGE_HOST,
                                summary = MIRROR_IMAGE_HOST,
                                selected = pictureSource == MIRROR_IMAGE_HOST,
                                onClick = { setPresetPictureSource(MIRROR_IMAGE_HOST) },
                            )
                            RadioButtonPreference(
                                title = strings.customHost,
                                summary = customHostSummary,
                                selected = isCustomHostSelected,
                                onClick = { isCustomHostSelected = true },
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextField(
                                    state = customHostState,
                                    label = strings.customHost,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                TextButton(
                                    text = strings.confirm,
                                    onClick = { setCustomPictureSource(customHostState.text.toString()) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 默认图片 Host：对齐 Flutter 版 ImageCatHost。
 */
internal const val DEFAULT_IMAGE_HOST = PixivHosts.HOST_PXIMG

/**
 * 镜像图片 Host：对齐 Flutter 版 ImageCatHost。
 */
internal const val MIRROR_IMAGE_HOST = PixivHosts.HOST_PIXIV_RE

/**
 * standard 网络模式 code：该模式下不显示图片源选择。
 */
internal const val NETWORK_MODE_STANDARD = HttpEngineDefaults.MODE_STANDARD
