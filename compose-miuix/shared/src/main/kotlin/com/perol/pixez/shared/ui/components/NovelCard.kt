package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perol.pixez.shared.data.model.Novel
import com.perol.pixez.shared.ui.LocalSettingsRepository
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.navigation.animation.novelTransitionBounds
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 小说卡片组件：
 * 遵循 Xiaomi HyperOS / MIUIX 规范，以横向排版卡片展示小说封面、标题、系列、作者、字数统计与收藏信息。
 */
@Composable
fun NovelCard(
    novel: Novel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onUserClick: ((Long) -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val settings = LocalSettingsRepository.current
    val changeVersion = settings.changeVersion.collectAsState().value
    val isAI = remember(novel.novelAIType) { novel.novelAIType == 2 }
    val showAIBadge = remember(isAI, settings.feedAIBadge, changeVersion) {
        isAI && settings.feedAIBadge
    }
    val novelA11yDescription = remember(novel.title, novel.user.name, novel.series?.title, showAIBadge, novel.textLength, novel.totalBookmarks) {
        buildString {
            append(strings.categoryNovel)
            append(": ")
            append(novel.title)
            novel.series?.title?.let {
                if (it.isNotBlank()) {
                    append(", ")
                    append(it)
                }
            }
            append(", ")
            append(strings.author)
            append(": ")
            append(novel.user.name)
            if (showAIBadge) {
                append(", ")
                append(strings.filterAi)
            }
            append(", ")
            append(strings.formatNovelWordCount(novel.textLength))
            append(", ")
            append("${novel.totalBookmarks} ")
            append(strings.bookmark)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .novelTransitionBounds(novelId = novel.id, cornerRadius = 16.dp)
            // 连续曲率裁剪；半径对齐 MIUIX Card 默认 16dp 圆角，保持视觉等效（MIUIX_Spec 3.3）。
            .squircleClip(16.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = novelA11yDescription
                onClick(label = strings.viewArtworkDetail) {
                    onClick()
                    true
                }
            },
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 封面缩略图（标准书籍比例 3:4）
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .aspectRatio(0.75f)
                    .squircleClip(8.dp),
            ) {
                PixivAsyncImage(
                    model = novel.imageUrls.medium.ifBlank { novel.imageUrls.squareMedium },
                    contentDescription = novel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )

                // AI 生成标识
                if (showAIBadge) {
                    MicroGlassBadge(
                        text = "AI",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp),
                    )
                }
            }

            // 文本信息区
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 112.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    // 系列标识（若存在）
                    val seriesTitle = novel.series?.title
                    if (!seriesTitle.isNullOrBlank()) {
                        Text(
                            text = seriesTitle,
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }

                    // 标题
                    Text(
                        text = novel.title,
                        style = MiuixTheme.textStyles.title3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }

                Column {
                    // 作者信息行
                    val authorRowModifier = if (onUserClick != null) {
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onUserClick(novel.user.id) }
                    } else {
                        Modifier
                    }
                    Row(
                        modifier = authorRowModifier,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PixivAsyncImage(
                            model = novel.user.profileImageUrls.medium,
                            contentDescription = novel.user.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape),
                        )
                        Text(
                            text = novel.user.name,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // 统计行：字数与收藏数
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.formatNovelWordCount(novel.textLength),
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Favorites),
                                contentDescription = strings.bookmark,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "${novel.totalBookmarks}",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }
}
