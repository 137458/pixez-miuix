package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.perol.pixez.shared.platform.illustDragAndDropSource
import com.perol.pixez.shared.ui.navigation.animation.illustTransitionBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleClip
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.data.model.isR18
import com.perol.pixez.shared.ui.LocalSettingsRepository
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 插画卡片：等比例展示封面缩略图，并在下方显示标题与作者。
 *
 * 使用 MIUIX Card 容器与设计语义色，支持画质选择、AI 标识与 NSFW 遮罩。
 */
@Composable
fun IllustCard(
    illust: Illust,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = LocalSettingsRepository.current
    val changeVersion = settings.changeVersion.collectAsState().value
    val previewUrl = remember(illust, settings.feedPreviewQuality, changeVersion) {
        resolveIllustCoverUrl(illust.imageUrls, settings.feedPreviewQuality)
    }

    val isAI = remember(illust.illustAIType) { illust.illustAIType == 2 }
    val showAIBadge = remember(isAI, settings.feedAIBadge) { (settings.feedAIBadge != false) && isAI }

    val strings = com.perol.pixez.shared.ui.i18n.LocalStrings.current
    val isNsfw = remember(illust, settings.nsfwMask, changeVersion) {
        (settings.nsfwMask == true) && illust.isR18()
    }

    val ratio = remember(illust.width, illust.height) {
        if (illust.width > 0 && illust.height > 0) {
            (illust.width.toFloat() / illust.height.toFloat()).coerceIn(0.5f, 2.0f)
        } else {
            1.0f
        }
    }

    val hapticFeedback = LocalHapticFeedback.current
    var showActionMenu by remember { mutableStateOf(false) }
    var showSaveConfirm by remember { mutableStateOf(false) }

    // 快捷操作无条件组合：helper 内部持有 rememberCoroutineScope，
    // 若挂在 showActionMenu 条件组内，菜单关闭瞬间作用域随之取消，
    // 长按后发起的下载/复制图片协程会被中途取消。
    val quickActions = rememberIllustQuickActions(illust) { showActionMenu = false }
    if (showActionMenu) {
        IllustActionMenu(
            show = true,
            showBan = true,
            onDismissRequest = { showActionMenu = false },
            onDownload = {
                when (resolveLongPressSaveGate(settings.longPressSaveConfirm)) {
                    LongPressSaveGate.SaveNow -> quickActions.onDownload()
                    LongPressSaveGate.RequireConfirm -> {
                        showActionMenu = false
                        showSaveConfirm = true
                    }
                }
            },
            onCopyInfo = quickActions.onCopyInfo,
            onCopyImage = quickActions.onCopyImage,
            onCopyLink = quickActions.onCopyLink,
            onShareLink = quickActions.onShareLink,
            onBan = quickActions.onBan,
        )
    }

    // 长按保存确认：只有显式点「确定」才继续保存，取消、点击外部与返回键一律中止。
    // 条件组合：卡片在网格里成批出现，弹窗只在真正需要确认时才进入组合。
    if (showSaveConfirm) {
        ConfirmDialog(
            show = true,
            title = strings.download,
            summary = illust.title,
            confirmText = strings.confirm,
            onConfirm = {
                showSaveConfirm = false
                quickActions.onDownload()
            },
            onDismiss = { showSaveConfirm = false },
        )
    }

    val illustA11yDescription = remember(illust.title, illust.user.name, illust.pageCount, showAIBadge, isNsfw) {
        buildString {
            append(illust.title)
            append(", ")
            append(strings.author)
            append(": ")
            append(illust.user.name)
            if (illust.pageCount > 1) append(", ${illust.pageCount}P")
            if (showAIBadge) append(", ${strings.filterAi}")
            if (isNsfw) append(", R-18")
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .illustDragAndDropSource(illust, 0)
            .illustTransitionBounds(illust.id, AppConstants.Layout.ILLUST_CARD_CORNER_RADIUS_DP.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = illustA11yDescription
                onClick(label = strings.viewArtworkDetail) {
                    onClick()
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(label = strings.menuMoreActions) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        showActionMenu = true
                        true
                    }
                )
            }
            .pointerInput(illust.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press &&
                            event.buttons.isSecondaryPressed
                        ) {
                            event.changes.forEach { it.consume() }
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            showActionMenu = true
                        }
                    }
                }
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    showActionMenu = true
                },
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            ) {
                if (isNsfw) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MiuixTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .squircleClip(8.dp)
                                    .background(
                                        color = MiuixTheme.colorScheme.error.copy(alpha = 0.15f),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "R-18",
                                    style = MiuixTheme.textStyles.title3,
                                    color = MiuixTheme.colorScheme.error,
                                )
                            }
                            Text(
                                text = strings.nsfwMaskSummaryOn,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                } else {
                    PixivAsyncImage(
                        model = previewUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (!isNsfw && illust.pageCount > 1) {
                    MicroGlassBadge(
                        text = "${illust.pageCount}P",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clearAndSetSemantics {},
                    )
                }

                if (!isNsfw && showAIBadge) {
                    MicroGlassBadge(
                        text = "AI",
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clearAndSetSemantics {},
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = illust.title,
                    style = MiuixTheme.textStyles.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Text(
                    text = illust.user.name,
                    style = MiuixTheme.textStyles.footnote1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

