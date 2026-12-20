package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * [MarkdownText] 配色与徽章外形参数：默认读 [MiuixTheme]，COUI 页面可显式传入 [CouiTheme] 令牌，
 * 避免在 ColorOS 皮肤下回退读取 MIUIX 颜色或 Squircle 裁剪。
 */
data class MarkdownTextColors(
    val accent: Color,
    val onSurface: Color,
    val newBadgeBackground: Color,
    val newBadgeText: Color,
    val optBadgeBackground: Color,
    val optBadgeText: Color,
    val fixBadgeBackground: Color,
    val fixBadgeText: Color,
    val divider: Color,
    val useCapsuleBadge: Boolean = false,
)

@Composable
fun defaultMiuixMarkdownColors(): MarkdownTextColors {
    val scheme = MiuixTheme.colorScheme
    return MarkdownTextColors(
        accent = scheme.primary,
        onSurface = scheme.onSurface,
        newBadgeBackground = scheme.primaryContainer.copy(alpha = 0.7f),
        newBadgeText = scheme.onPrimaryContainer,
        optBadgeBackground = scheme.surfaceContainerHigh,
        optBadgeText = scheme.primary,
        fixBadgeBackground = scheme.surfaceContainerHigh,
        fixBadgeText = scheme.onSurface,
        divider = scheme.dividerLine,
        useCapsuleBadge = false,
    )
}

/**
 * 针对更新日志与说明文档轻量级 Markdown 渲染器。
 * 支持标题（# ~ ####）、无序列表（- / *）、有序列表、加粗（**text**）、行内代码（`code`）及段落间距。
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    baseFontSize: Int = 13,
    colors: MarkdownTextColors = defaultMiuixMarkdownColors(),
    onLinkClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val linkColor = colors.accent
    val bodyBaseStyle = TextStyle(
        fontSize = baseFontSize.sp,
        lineHeight = (baseFontSize + 6.5).sp,
        color = colors.onSurface,
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val isFirst = index == 0
                    val cleanText = block.text.trim()
                    val categoryKind = detectChangelogCategory(cleanText)

                    if (!isFirst) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (categoryKind != null) {
                        ChangelogCategoryBadge(
                            title = cleanText,
                            kind = categoryKind,
                            baseFontSize = baseFontSize,
                            colors = colors,
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 3.dp, height = (baseFontSize + 2).dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(colors.accent),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val headingSize = when (block.level) {
                                1 -> (baseFontSize + 4).sp
                                2 -> (baseFontSize + 2).sp
                                else -> (baseFontSize + 1).sp
                            }
                            BasicText(
                                text = buildAnnotatedContent(block.text, linkColor, onLinkClick),
                                modifier = Modifier.weight(1f),
                                style = TextStyle(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = headingSize,
                                    color = colors.accent,
                                ),
                            )
                        }
                    }
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.5.dp, end = 8.dp)
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.85f)),
                        )
                        BasicText(
                            text = buildAnnotatedContent(block.text, linkColor, onLinkClick),
                            modifier = Modifier.weight(1f),
                            style = bodyBaseStyle,
                        )
                    }
                }

                is MarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        BasicText(
                            text = "${block.number}. ",
                            style = bodyBaseStyle.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                            ),
                        )
                        BasicText(
                            text = buildAnnotatedContent(block.text, linkColor, onLinkClick),
                            modifier = Modifier.weight(1f),
                            style = bodyBaseStyle,
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    BasicText(
                        text = buildAnnotatedContent(block.text, linkColor, onLinkClick),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        style = bodyBaseStyle,
                    )
                }

                is MarkdownBlock.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(0.5.dp)
                            .background(colors.divider),
                    )
                }
            }
        }
    }
}

/**
 * 更新日志分类类别（新增、优化、修复）。
 */
internal enum class CategoryKind {
    NEW,
    OPTIMIZATION,
    FIX,
}

/**
 * 检测标题是否属于标准更新日志分类。
 */
internal fun detectChangelogCategory(text: String): CategoryKind? {
    val lower = text.lowercase()
    return when {
        lower.contains("新增") || lower.contains("新特性") || lower.contains("feature") || lower == "new" -> CategoryKind.NEW
        lower.contains("优化") || lower.contains("改进") || lower.contains("improvement") || lower.contains("optimize") -> CategoryKind.OPTIMIZATION
        lower.contains("修复") || lower.contains("fix") || lower.contains("bug") -> CategoryKind.FIX
        else -> null
    }
}

/**
 * 更新日志分类徽章：MIUIX 走 Squircle，COUI 走胶囊圆角。
 */
@Composable
private fun ChangelogCategoryBadge(
    title: String,
    kind: CategoryKind,
    baseFontSize: Int,
    colors: MarkdownTextColors,
) {
    val (badgeBg, badgeText) = when (kind) {
        CategoryKind.NEW -> colors.newBadgeBackground to colors.newBadgeText
        CategoryKind.OPTIMIZATION -> colors.optBadgeBackground to colors.optBadgeText
        CategoryKind.FIX -> colors.fixBadgeBackground to colors.fixBadgeText
    }
    val clipModifier = if (colors.useCapsuleBadge) {
        Modifier.clip(RoundedCornerShape(999.dp))
    } else {
        Modifier.squircleClip(6.dp)
    }

    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .then(clipModifier)
            .background(badgeBg)
            .padding(horizontal = 8.dp, vertical = 2.5.dp),
    ) {
        BasicText(
            text = title,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = (baseFontSize - 1).sp,
                color = badgeText,
            ),
        )
    }
}

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val text: String) : MarkdownBlock
    data class NumberedItem(val number: String, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    object Divider : MarkdownBlock
}

private val MARKDOWN_NUMBERED_ITEM_PATTERN = Regex("""^\d+\.\s+.*""")

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val lines = markdown.lines()
    val blocks = mutableListOf<MarkdownBlock>()

    for (rawLine in lines) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue

        when {
            line.startsWith("---") || line.startsWith("***") || line.startsWith("___") -> {
                blocks.add(MarkdownBlock.Divider)
            }
            line.startsWith("#### ") -> {
                blocks.add(MarkdownBlock.Heading(level = 4, text = line.removePrefix("#### ").trim()))
            }
            line.startsWith("### ") -> {
                blocks.add(MarkdownBlock.Heading(level = 3, text = line.removePrefix("### ").trim()))
            }
            line.startsWith("## ") -> {
                blocks.add(MarkdownBlock.Heading(level = 2, text = line.removePrefix("## ").trim()))
            }
            line.startsWith("# ") -> {
                blocks.add(MarkdownBlock.Heading(level = 1, text = line.removePrefix("# ").trim()))
            }
            line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ") -> {
                blocks.add(MarkdownBlock.BulletItem(text = line.substring(2).trim()))
            }
            line.matches(MARKDOWN_NUMBERED_ITEM_PATTERN) -> {
                val num = line.substringBefore('.')
                val content = line.substringAfter('.').trim()
                blocks.add(MarkdownBlock.NumberedItem(number = num, text = content))
            }
            else -> {
                blocks.add(MarkdownBlock.Paragraph(text = line))
            }
        }
    }

    return blocks
}

internal fun buildAnnotatedContent(
    rawText: String,
    linkColor: Color,
    onLinkClick: ((String) -> Unit)? = null,
): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        val len = rawText.length

        while (i < len) {
            // **加粗**
            if (rawText.startsWith("**", i)) {
                val end = rawText.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(rawText.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }

            // `代码`
            if (rawText.startsWith("`", i)) {
                val end = rawText.indexOf("`", i + 1)
                if (end != -1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        )
                    ) {
                        append(rawText.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }

            // [链接文字](url)
            if (rawText[i] == '[') {
                val linkTextEnd = rawText.indexOf("](", i + 1)
                if (linkTextEnd != -1) {
                    val urlEnd = rawText.indexOf(")", linkTextEnd + 2)
                    if (urlEnd != -1) {
                        val label = rawText.substring(i + 1, linkTextEnd)
                        val url = rawText.substring(linkTextEnd + 2, urlEnd)
                        // LinkAnnotation 让 Text 自己处理点击；只保留 PR 说明里约定的三种标记，
                        // 图片、标题等富文本不在这里解析。说明来自远端，点击必须经调用方
                        // 注入的安全打开逻辑（openSafeUrl）而不是交给系统默认处理。
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                ),
                                linkInteractionListener = onLinkClick?.let { click ->
                                    { click(url) }
                                },
                            )
                        ) {
                            append(label)
                        }
                        i = urlEnd + 1
                        continue
                    }
                }
            }

            append(rawText[i])
            i++
        }
    }
}
