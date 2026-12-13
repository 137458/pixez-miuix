/**
 * [IllustDetailTopBar]「更多操作」玻璃菜单条目构建。
 *
 * 本文件只把参数映射为菜单行模型；弹层外观与关闭行为由
 * `IllustDetailTopBar` 内的玻璃弹层负责，复制 / 分享 / 屏蔽的协程逻辑集中在此。
 *
 * 条目图标以 [ImageVector] 承载：玻璃菜单行 `GlassPopupItem` 只接受 ImageVector，
 * 不接受 Miuix `DropdownItem` 的 @Composable 图标闭包。
 */

package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import coil3.PlatformContext
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.repository.BanRepository
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.platform.IllustClipboard
import com.perol.pixez.shared.platform.IllustShare
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.utils.openSafeUrl
import com.perol.pixez.shared.utils.suspendRunCatchingNonCancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.symbol.toImageVector

/** GlassPopupItem 需要静态向量，详情页和阅读器共用同一组图标。 */
internal object GlassMenuIcons {
    val copy = MiuixIcons.Symbol.Copy.toImageVector()
    val show = MiuixIcons.Symbol.Show.toImageVector()
    val link = MiuixIcons.Symbol.Link.toImageVector()
    val share = MiuixIcons.Symbol.Share.toImageVector()
    val search = MiuixIcons.Symbol.Search.toImageVector()
    val blocklist = MiuixIcons.Symbol.Blocklist.toImageVector()
}

/**
 * 玻璃菜单的单行条目：文案 + 图标 + 点击动作。
 */
internal class IllustDetailMoreMenuRow(
    val text: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * 一组玻璃菜单行；组与组之间由弹层内容绘制 [GlassMenuDivider]。
 */
internal class IllustDetailMoreMenuGroup(
    val rows: List<IllustDetailMoreMenuRow>,
)

/**
 * 玻璃菜单的组间分隔线，间距与粗细取菜单组件的默认值。
 */
@Composable
internal fun GlassMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(
            horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
            vertical = GlassPopupDefaults.DividerPaddingVertical,
        ),
        thickness = GlassPopupDefaults.DividerThickness,
    )
}

/**
 * 构建「更多操作」菜单条目，按功能分三组：
 * 复制信息 / 复制图片 / 复制链接；分享作品 / 浏览器打开 / SauceNao 搜图；屏蔽作品与屏蔽画师（作品未屏蔽时）。
 */
internal fun buildIllustDetailMoreMenuEntries(
    strings: AppStrings,
    illust: Illust,
    isBanned: Boolean,
    banRepository: BanRepository,
    onBanSuccess: () -> Unit,
    onToast: (ToastData) -> Unit,
    clipboard: IllustClipboard,
    share: IllustShare,
    context: PlatformContext,
    coroutineScope: CoroutineScope,
    copyInfoTemplate: String = SettingsRepository.DEFAULT_COPY_TEXT_FORMAT,
): List<IllustDetailMoreMenuGroup> = buildList {
    add(
        IllustDetailMoreMenuGroup(
            rows = listOf(
                IllustDetailMoreMenuRow(
                    text = strings.menuCopyInfo,
                    icon = GlassMenuIcons.copy,
                    onClick = {
                        val text = buildIllustCopyInfo(illust, copyInfoTemplate)
                        runClipboardShare(
                            success = ToastData(strings.copiedToClipboard, ToastType.Success),
                            failurePrefix = "${strings.copy}${strings.failedSuffix}",
                            onToast = onToast,
                        ) { clipboard.copy(text) }
                    },
                ),
                IllustDetailMoreMenuRow(
                    text = strings.menuCopyImage,
                    icon = GlassMenuIcons.show,
                    onClick = {
                        coroutineScope.launch {
                            suspendRunClipboardShare(
                                success = ToastData(strings.imageCopySuccess, ToastType.Success),
                                failurePrefix = strings.menuCopyImage,
                                onToast = onToast,
                            ) {
                                withContext(Dispatchers.IO) {
                                    val candidateUrls = listOf(
                                        illust.imageUrls.large,
                                        illust.imageUrls.medium,
                                        illust.imageUrls.squareMedium,
                                    )
                                    val bytes = extractCachedImageBytes(context, candidateUrls)
                                    bytes?.let { clipboard.copyImage(it) } ?: throw IllegalStateException(strings.imageNoCacheFound)
                                }
                            }
                        }
                    },
                ),
                IllustDetailMoreMenuRow(
                    text = strings.menuCopyLink,
                    icon = GlassMenuIcons.link,
                    onClick = {
                        val link = buildIllustShareLink(illust)
                        runClipboardShare(
                            success = ToastData(strings.copiedToClipboard, ToastType.Success),
                            failurePrefix = "${strings.copy}${strings.failedSuffix}",
                            onToast = onToast,
                        ) { clipboard.copy(link) }
                    },
                ),
            ),
        ),
    )
    add(
        IllustDetailMoreMenuGroup(
            rows = listOf(
                IllustDetailMoreMenuRow(
                    text = strings.share,
                    icon = GlassMenuIcons.share,
                    onClick = {
                        val link = buildIllustShareLink(illust)
                        runClipboardShare(
                            success = ToastData(strings.share, ToastType.Success),
                            failurePrefix = strings.share,
                            onToast = onToast,
                        ) { share.share(link, illust.title) }
                    },
                ),
                IllustDetailMoreMenuRow(
                    text = strings.openInBrowser,
                    icon = GlassMenuIcons.link,
                    onClick = {
                        openSafeUrl(buildIllustShareLink(illust), strings, onError = { onToast(ToastData(it, ToastType.Error)) })
                    },
                ),
                IllustDetailMoreMenuRow(
                    text = strings.menuSauceNao,
                    icon = GlassMenuIcons.search,
                    onClick = {
                        val imgUrl = illust.imageUrls.medium.ifEmpty { illust.imageUrls.large }
                        val sauceUrl = buildSauceNaoUrl(imgUrl)
                        openSafeUrl(sauceUrl, strings, onError = { onToast(ToastData(it, ToastType.Error)) })
                    },
                ),
            ),
        ),
    )
    if (!isBanned) {
        add(
            IllustDetailMoreMenuGroup(
                rows = listOf(
                    IllustDetailMoreMenuRow(
                        text = strings.menuBanWork,
                        icon = GlassMenuIcons.blocklist,
                        onClick = {
                            coroutineScope.launch {
                                suspendRunCatchingNonCancel {
                                    banRepository.insertBanIllust(illust.id, illust.title)
                                }.fold(
                                    onSuccess = {
                                        onBanSuccess()
                                        onToast(ToastData(strings.menuBanWork, ToastType.Success))
                                    },
                                    onFailure = { e -> onToast(actionFailureToast(strings.menuBanWork, e, strings)) },
                                )
                            }
                        },
                    ),
                    IllustDetailMoreMenuRow(
                        text = strings.menuBanUser,
                        icon = GlassMenuIcons.blocklist,
                        onClick = {
                            coroutineScope.launch {
                                suspendRunCatchingNonCancel {
                                    banRepository.insertBanUser(illust.user.id, illust.user.name)
                                }.fold(
                                    onSuccess = {
                                        onBanSuccess()
                                        onToast(ToastData(strings.menuBanUser, ToastType.Success))
                                    },
                                    onFailure = { e -> onToast(actionFailureToast(strings.menuBanUser, e, strings)) },
                                )
                            }
                        },
                    ),
                ),
            ),
        )
    }
}
