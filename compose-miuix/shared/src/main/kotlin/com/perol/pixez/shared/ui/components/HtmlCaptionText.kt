package com.perol.pixez.shared.ui.components

import com.perol.pixez.shared.utils.HtmlUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 作品简介与文案富文本渲染组件。
 *
 * 核心特性：
 * 1. 完整解析 Pixiv 格式简介（包括 `<a href="...">`、`<br>`、`<p>`、`<b>`、`<i>`、`<u>`、`<s>` 以及 HTML 实体转义）。
 * 2. 自动识别纯文本中的裸写 URL、Pixiv 快捷 ID（illust_id、user_id、series_id、novel_id 等）并赋予可点击超链接能力。
 * 3. 智能解包 Pixiv 出站跳转链接（`jump.php?url=...`），直达目标地址并消除中间跳转拦截。
 * 4. 采用 Compose Multiplatform 现代 [LinkAnnotation.Url] 机制，支持视觉下划线、悬停与点击反馈。
 * 5. 智能路由分发：
 *    - 画师主页：`pixiv://users/{id}`、`pixiv.net/users/{id}`、`user_id=123` 等 -> [onUserClick]
 *    - 插画详情：`pixiv://illusts/{id}`、`pixiv.net/artworks/{id}`、`illust_id=123` 等 -> [onIllustClick]
 *    - 插画系列：`pixiv://series/{id}`、`pixiv.net/user/{uid}/series/{id}` 等 -> [onIllustSeriesClick]
 *    - 小说详情：`pixiv://novels/{id}`、`pixiv.net/novel/show.php?id={id}` 等 -> [onNovelClick]
 *    - 标签搜索：`pixiv://tags/{tag}`、`pixiv.net/tags/{tag}` 等 -> [onTagClick]
 *    - 外部 Web URL -> 调用 [onLinkClick]（无默认实现，由调用方显式传入；简介为外部不可信输入，
 *      调用方应经 [com.perol.pixez.shared.ui.utils.openSafeUrl] 做 scheme 白名单校验后再打开）
 * 6. 支持长文案折叠/展开与文本框长按选取复制（[SelectionContainer]）。
 */
@Composable
fun HtmlCaptionText(
    html: String,
    modifier: Modifier = Modifier,
    onUserClick: ((Long) -> Unit)? = null,
    onIllustClick: ((Long) -> Unit)? = null,
    onIllustSeriesClick: ((Long) -> Unit)? = null,
    onNovelClick: ((Long) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onLinkClick: (String) -> Unit,
    style: TextStyle = MiuixTheme.textStyles.body2,
    color: Color = MiuixTheme.colorScheme.onSurface,
    linkColor: Color = MiuixTheme.colorScheme.primary,
    toggleStyle: TextStyle = MiuixTheme.textStyles.footnote1,
    collapsible: Boolean = true,
    collapsedMaxLines: Int = 4,
    selectable: Boolean = true,
) {
    if (html.isBlank()) return

    val strings = LocalStrings.current
    // 展开态随文案重置：换作品后沿用上一次的展开结果会让折叠开关失去意义。
    var isExpanded by remember(html) { mutableStateOf(false) }

    val linkClickListener = remember(onUserClick, onIllustClick, onIllustSeriesClick, onNovelClick, onTagClick, onLinkClick) {
        { rawUrl: String ->
            handleCaptionLink(
                url = rawUrl,
                onUserClick = onUserClick,
                onIllustClick = onIllustClick,
                onIllustSeriesClick = onIllustSeriesClick,
                onNovelClick = onNovelClick,
                onTagClick = onTagClick,
                onLinkClick = onLinkClick,
            )
        }
    }

    val annotatedString = remember(html, linkColor, linkClickListener) {
        parseHtmlCaption(
            html = html,
            linkColor = linkColor,
            onLinkClick = linkClickListener,
        )
    }

    // 计算是否有较多行数可能需要折叠控制
    val isLongText = remember(annotatedString) {
        annotatedString.text.lines().size > collapsedMaxLines || annotatedString.text.length > 200
    }

    Column(modifier = modifier.animateContentSize()) {
        val textComposable = @Composable {
            BasicText(
                text = annotatedString,
                style = style.copy(color = color),
                maxLines = if (collapsible && !isExpanded && isLongText) collapsedMaxLines else Int.MAX_VALUE,
                overflow = if (collapsible && !isExpanded && isLongText) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (selectable) {
            SelectionContainer {
                textComposable()
            }
        } else {
            textComposable()
        }

        if (collapsible && isLongText) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                contentAlignment = Alignment.CenterEnd,
            ) {
                BasicText(
                    text = if (isExpanded) strings.collapse else strings.expand,
                    style = toggleStyle.copy(color = linkColor),
                )
            }
        }
    }
}

/**
 * 解码 URL 百分号编码（例如 `%2F` -> `/`），委托至 [HtmlUtils]。
 */
internal fun decodeUrlPercent(input: String): String = HtmlUtils.decodeUrlPercent(input)

/**
 * 解包 Pixiv 外链跳转地址（jump.php），提取出真实目标 URL 并解码。
 */
internal fun unwrapPixivJumpUrl(url: String): String {
    val jumpIndex = url.indexOf("jump.php")
    if (jumpIndex < 0) return url
    val queryIndex = url.indexOf('?', jumpIndex)
    if (queryIndex < 0 || queryIndex + 1 >= url.length) return url
    val queryString = url.substring(queryIndex + 1)
    val firstParameter = queryString.substringBefore('&')
    val firstEq = firstParameter.indexOf('=')
    val rawTarget = if (firstEq > 0 && firstParameter.substring(0, firstEq).equals("url", ignoreCase = true)) {
        val firstValue = firstParameter.substring(firstEq + 1)
        // 未百分号编码的目标 URL 自带查询参数（如 url=https://example.com/p?x=1&y=2）时保留后续 & 片段；
        // 否则仅截取当前 url 参数值，避免把 jump.php 自身的 &ref= 等参数拼进目标链接。
        if (firstValue.contains("://") && firstValue.contains('?')) {
            queryString.substring(firstEq + 1)
        } else {
            firstValue
        }
    } else {
        queryString
            .split('&')
            .firstNotNullOfOrNull { param ->
                val eq = param.indexOf('=')
                if (eq > 0 && param.substring(0, eq).equals("url", ignoreCase = true)) {
                    param.substring(eq + 1)
                } else {
                    null
                }
            }
            ?: queryString
    }
    val decoded = decodeUrlPercent(rawTarget).trim()
    return if (decoded.isNotBlank()) decoded else url
}

/**
 * 链接路由分发：优先将 Pixiv 站内深层链接重定向为 App 内部页面跳转，外部链接唤起浏览器。
 */
internal fun handleCaptionLink(
    url: String,
    onUserClick: ((Long) -> Unit)? = null,
    onIllustClick: ((Long) -> Unit)? = null,
    onIllustSeriesClick: ((Long) -> Unit)? = null,
    onNovelClick: ((Long) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onLinkClick: (String) -> Unit,
) {
    val cleanUrl = unwrapPixivJumpUrl(url.trim())

    // 1. Pixiv User 协议或 Web 用户主页链接
    val userMatch = CAPTION_USER_PATTERN.find(cleanUrl)
    if (userMatch != null) {
        val userId = (userMatch.groups[1]?.value ?: userMatch.groups[2]?.value)?.toLongOrNull()
        if (userId != null && onUserClick != null) {
            onUserClick(userId)
            return
        }
    }

    // 2. Pixiv Illust 协议或 Web 画作详情链接
    val illustMatch = CAPTION_ILLUST_PATTERN.find(cleanUrl)
    if (illustMatch != null) {
        val illustId = (illustMatch.groups[1]?.value ?: illustMatch.groups[2]?.value)?.toLongOrNull()
        if (illustId != null && onIllustClick != null) {
            onIllustClick(illustId)
            return
        }
    }

    // 3. Pixiv 系列（Series）链接
    val seriesMatch = CAPTION_SERIES_PATTERN.find(cleanUrl)
    if (seriesMatch != null) {
        val seriesId = seriesMatch.groupValues[1].toLongOrNull()
        if (seriesId != null && onIllustSeriesClick != null) {
            onIllustSeriesClick(seriesId)
            return
        }
    }

    // 4. Pixiv 小说（Novel）链接
    val novelMatch = CAPTION_NOVEL_PATTERN.find(cleanUrl)
    if (novelMatch != null) {
        val novelId = (novelMatch.groups[1]?.value ?: novelMatch.groups[2]?.value)?.toLongOrNull()
        if (novelId != null && onNovelClick != null) {
            onNovelClick(novelId)
            return
        }
    }

    // 5. Pixiv 标签（Tag）链接
    val tagMatch = CAPTION_TAG_PATTERN.find(cleanUrl)
    if (tagMatch != null) {
        val rawTag = decodeUrlPercent(tagMatch.groupValues[1])
        if (rawTag.isNotBlank() && onTagClick != null) {
            onTagClick(rawTag)
            return
        }
    }

    // 6. 通用外部链接与协议补全
    val targetUrl = when {
        cleanUrl.startsWith("http://", ignoreCase = true) ||
        cleanUrl.startsWith("https://", ignoreCase = true) ||
        cleanUrl.startsWith("mailto:", ignoreCase = true) -> cleanUrl
        cleanUrl.startsWith("www.", ignoreCase = true) ||
        cleanUrl.contains(".com", ignoreCase = true) ||
        cleanUrl.contains(".net", ignoreCase = true) ||
        cleanUrl.contains(".org", ignoreCase = true) ||
        cleanUrl.contains(".jp", ignoreCase = true) ||
        cleanUrl.contains(".cc", ignoreCase = true) ||
        cleanUrl.contains(".me", ignoreCase = true) ||
        cleanUrl.contains(".pm", ignoreCase = true) ||
        cleanUrl.contains(".tv", ignoreCase = true) -> "https://$cleanUrl"
        else -> cleanUrl
    }
    onLinkClick(targetUrl)
}

/**
 * 解析 Pixiv HTML 简介文案为带有 [LinkAnnotation.Url] 的 [AnnotatedString]。
 */
internal fun parseHtmlCaption(
    html: String,
    linkColor: Color,
    onLinkClick: (String) -> Unit,
): AnnotatedString {
    // 1. 规范化换行标签、段落与块级标签
    val preprocessed = html
        .replace(LINE_BREAK_TAG_PATTERN, "\n")
        .replace(BLOCK_CLOSE_TAG_PATTERN, "\n")
        .replace(BLOCK_OPEN_TAG_PATTERN, "\n")
        .replace(MULTI_NEWLINE_PATTERN, "\n\n")
        .trim()

    // 2. 构造分词正则：匹配 <a href="...">...</a>、<b>...</b>、<i>...</i>、<u>...</u>、<s>...</s> 及其他未识别 HTML 标签
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Medium,
        ),
        hoveredStyle = SpanStyle(
            color = linkColor.copy(alpha = 0.8f),
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Medium,
        ),
        pressedStyle = SpanStyle(
            color = linkColor.copy(alpha = 0.6f),
            textDecoration = TextDecoration.Underline,
            fontWeight = FontWeight.Medium,
        ),
    )

    return buildAnnotatedString {
        var lastIndex = 0
        CAPTION_TOKEN_PATTERN.findAll(preprocessed).forEach { matchResult ->
            val range = matchResult.range

            // 匹配标签前的普通文本（可能包含裸写 URL 或 Pixiv ID 快捷方式）
            if (range.first > lastIndex) {
                val plainChunk = preprocessed.substring(lastIndex, range.first)
                appendPlainChunkWithAutoLinks(
                    chunk = plainChunk,
                    linkStyles = linkStyles,
                    onLinkClick = onLinkClick,
                )
            }

            val href = matchResult.groups[1]?.value ?: matchResult.groups[2]?.value
            val anchorText = matchResult.groups[3]?.value
            val isBold = matchResult.groups[4] != null
            val boldText = matchResult.groups[5]?.value
            val isItalic = matchResult.groups[6] != null
            val italicText = matchResult.groups[7]?.value
            val isUnderline = matchResult.groups[8] != null
            val underlineText = matchResult.groups[9]?.value
            val isStrike = matchResult.groups[10] != null
            val strikeText = matchResult.groups[11]?.value

            when {
                href != null && anchorText != null -> {
                    // 如果 anchorText 中含有嵌套标签，清除标签后解码实体
                    val cleanAnchorText = decodeHtmlEntities(stripHtmlTags(anchorText))
                    val unwrappedHref = unwrapPixivJumpUrl(href)
                    withLink(
                        LinkAnnotation.Url(
                            url = unwrappedHref,
                            styles = linkStyles,
                            linkInteractionListener = { annotation ->
                                val target = (annotation as? LinkAnnotation.Url)?.url ?: unwrappedHref
                                onLinkClick(target)
                            }
                        )
                    ) {
                        append(cleanAnchorText)
                    }
                }
                isBold && boldText != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(decodeHtmlEntities(stripHtmlTags(boldText)))
                    }
                }
                isItalic && italicText != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(decodeHtmlEntities(stripHtmlTags(italicText)))
                    }
                }
                isUnderline && underlineText != null -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                        append(decodeHtmlEntities(stripHtmlTags(underlineText)))
                    }
                }
                isStrike && strikeText != null -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        append(decodeHtmlEntities(stripHtmlTags(strikeText)))
                    }
                }
            }

            lastIndex = range.last + 1
        }

        // 剩余末尾文本
        if (lastIndex < preprocessed.length) {
            val remaining = preprocessed.substring(lastIndex)
            appendPlainChunkWithAutoLinks(
                chunk = remaining,
                linkStyles = linkStyles,
                onLinkClick = onLinkClick,
            )
        }
    }
}

/** user 链接识别模式（[handleCaptionLink] 第 1 顺位）。 */
private val CAPTION_USER_PATTERN = Regex(
        """(?:pixiv://(?:users?|members?)/|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?(?:users/|u/))(\d+)""" +
        """|https?://(?:www\.)?pixiv\.net/member\.php\?(?:[^#]*&)?id=(\d+)""",
        RegexOption.IGNORE_CASE
)

/** illust 链接识别模式（[handleCaptionLink] 第 2 顺位）。 */
private val CAPTION_ILLUST_PATTERN = Regex(
        """(?:pixiv://(?:illusts?|artworks)/|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?(?:artworks/|i/))(\d+)""" +
        """|https?://(?:www\.)?pixiv\.net/member_illust\.php\?(?:[^#]*&)?illust_id=(\d+)""",
        RegexOption.IGNORE_CASE
)

/** series 链接识别模式（[handleCaptionLink] 第 3 顺位）。 */
private val CAPTION_SERIES_PATTERN = Regex(
        """(?:pixiv://(?:illust/)?series/|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?(?:user/\d+/series/|series/))(\d+)""",
        RegexOption.IGNORE_CASE
)

/** novel 链接识别模式（[handleCaptionLink] 第 4 顺位）。 */
private val CAPTION_NOVEL_PATTERN = Regex(
        """(?:pixiv://novels?/|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?novels/)(\d+)""" +
        """|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?novel/show\.php\?(?:[^#]*&)?id=(\d+)""",
        RegexOption.IGNORE_CASE
)

/** tag 链接识别模式（[handleCaptionLink] 第 5 顺位）。 */
private val CAPTION_TAG_PATTERN = Regex(
        """(?:pixiv://tags/|https?://(?:www\.)?pixiv\.net/(?:[a-zA-Z_-]+/)?tags/)([^/?#]+)""",
        RegexOption.IGNORE_CASE
)

// 解析期正则一律提升到顶层：每次解析现编译会让每次点击都重复付出编译开销。
private val LINE_BREAK_TAG_PATTERN = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val BLOCK_CLOSE_TAG_PATTERN = Regex("""</(?:p|div|li|h[1-6])>""", RegexOption.IGNORE_CASE)
private val BLOCK_OPEN_TAG_PATTERN = Regex("""<(?:p|div|li|h[1-6])[^>]*>""", RegexOption.IGNORE_CASE)
private val MULTI_NEWLINE_PATTERN = Regex("""\n{3,}""")

/** HTML 简介分词：链接、粗体、斜体、下划线、删除线与未识别标签。 */
private val CAPTION_TOKEN_PATTERN = Regex(
    """<a\s+[^>]*href=(?:["']([^"']*)["']|([^\s>]+))[^>]*>(.*?)</a>""" +
    """|<(b|strong)>(.*?)</\4>""" +
    """|<(i|em)>(.*?)</\6>""" +
    """|<(u|ins)>(.*?)</\8>""" +
    """|<(s|strike|del)>(.*?)</\10>""" +
    """|<[^>]+>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private val AUTO_LINK_PATTERN = Regex(
    // 1. 标准 HTTP/HTTPS URL
    """(https?://[^\s<>"'`()]+)""" +
    // 2. 常见无协议域名 URL (如 twitter.com/user, fanbox.cc, pixiv.me/user, www.pixiv.net)
    """|((?:www\.|pixiv\.me/|(?:[a-zA-Z0-9-]+\.)+(?:com|net|org|jp|cc|pm|tv|io|moe|me|art)\b)(?:/[^\s<>"'`()]*)?)""" +
    // 3. Pixiv 作品 ID 缩写 (illust_id=123, illust_id: 123, illust: 123)
    """|(?:illust_id|illust)\s*[:=]\s*(\d+)""" +
    // 4. Pixiv 用户 ID 缩写 (user_id=123, uid: 123, user: 123)
    """|(?:user_id|uid|user)\s*[:=]\s*(\d+)""" +
    // 5. Pixiv 系列 ID 缩写 (series_id=123, series: 123)
    """|(?:series_id|series)\s*[:=]\s*(\d+)""" +
    // 6. Pixiv 小说 ID 缩写 (novel_id=123, novel: 123)
    """|(?:novel_id|novel)\s*[:=]\s*(\d+)""",
    RegexOption.IGNORE_CASE
)

/**
 * 清除字符串中的 HTML 标签，委托至 [HtmlUtils]。
 */
internal fun stripHtmlTags(input: String): String = HtmlUtils.stripHtmlTags(input)

/**
 * 去除 URL 末尾由于标点符号贴附而多匹配的符号（例如句子末尾句号、逗号等）。
 */
internal fun trimTrailingUrlPunctuation(url: String): Pair<String, String> {
    // 括号配对与右端剥离各扫一遍：每轮对 take 子串做 count 的旧写法会把长尾标点退化成平方复杂度。
    var openParens = 0
    var closeParens = 0
    var openBrackets = 0
    var closeBrackets = 0
    for (ch in url) {
        when (ch) {
            '(' -> openParens++
            ')' -> closeParens++
            '[' -> openBrackets++
            ']' -> closeBrackets++
        }
    }
    var endIndex = url.length
    while (endIndex > 0) {
        val lastChar = url[endIndex - 1]
        if (lastChar !in ".,;:!?)]\"'") break
        // 成对括号属于 URL 本身（如维基百科条目），只有落单的右括号才当作句末标点剥离。
        if (lastChar == ')' && openParens >= closeParens) break
        if (lastChar == ']' && openBrackets >= closeBrackets) break
        if (lastChar == ')') closeParens--
        if (lastChar == ']') closeBrackets--
        endIndex--
    }
    return url.substring(0, endIndex) to url.substring(endIndex)
}

/**
 * 将普通文本片段中的裸写 URL 及 Pixiv ID 自动识别为超链接并追加至 [AnnotatedString.Builder]。
 */
private fun AnnotatedString.Builder.appendPlainChunkWithAutoLinks(
    chunk: String,
    linkStyles: TextLinkStyles,
    onLinkClick: (String) -> Unit,
) {
    val decoded = decodeHtmlEntities(chunk)
    var lastIndex = 0

    AUTO_LINK_PATTERN.findAll(decoded).forEach { matchResult ->
        val range = matchResult.range
        if (range.first > lastIndex) {
            append(decoded.substring(lastIndex, range.first))
        }

        val httpUrl = matchResult.groups[1]?.value
        val domainUrl = matchResult.groups[2]?.value
        val illustId = matchResult.groups[3]?.value
        val userId = matchResult.groups[4]?.value
        val seriesId = matchResult.groups[5]?.value
        val novelId = matchResult.groups[6]?.value

        when {
            httpUrl != null -> {
                val (cleanUrl, trailing) = trimTrailingUrlPunctuation(httpUrl)
                withLink(
                    LinkAnnotation.Url(
                        url = cleanUrl,
                        styles = linkStyles,
                        linkInteractionListener = { annotation ->
                            val target = (annotation as? LinkAnnotation.Url)?.url ?: cleanUrl
                            onLinkClick(target)
                        }
                    )
                ) {
                    append(cleanUrl)
                }
                if (trailing.isNotEmpty()) {
                    append(trailing)
                }
            }
            domainUrl != null -> {
                val (cleanUrl, trailing) = trimTrailingUrlPunctuation(domainUrl)
                val target = "https://$cleanUrl"
                withLink(
                    LinkAnnotation.Url(
                        url = target,
                        styles = linkStyles,
                        linkInteractionListener = { annotation ->
                            val finalTarget = (annotation as? LinkAnnotation.Url)?.url ?: target
                            onLinkClick(finalTarget)
                        }
                    )
                ) {
                    append(cleanUrl)
                }
                if (trailing.isNotEmpty()) {
                    append(trailing)
                }
            }
            illustId != null -> {
                val target = "pixiv://illusts/$illustId"
                withLink(
                    LinkAnnotation.Url(
                        url = target,
                        styles = linkStyles,
                        linkInteractionListener = { onLinkClick(target) }
                    )
                ) {
                    append(matchResult.value)
                }
            }
            userId != null -> {
                val target = "pixiv://users/$userId"
                withLink(
                    LinkAnnotation.Url(
                        url = target,
                        styles = linkStyles,
                        linkInteractionListener = { onLinkClick(target) }
                    )
                ) {
                    append(matchResult.value)
                }
            }
            seriesId != null -> {
                val target = "pixiv://series/$seriesId"
                withLink(
                    LinkAnnotation.Url(
                        url = target,
                        styles = linkStyles,
                        linkInteractionListener = { onLinkClick(target) }
                    )
                ) {
                    append(matchResult.value)
                }
            }
            novelId != null -> {
                val target = "pixiv://novels/$novelId"
                withLink(
                    LinkAnnotation.Url(
                        url = target,
                        styles = linkStyles,
                        linkInteractionListener = { onLinkClick(target) }
                    )
                ) {
                    append(matchResult.value)
                }
            }
            else -> {
                append(matchResult.value)
            }
        }

        lastIndex = range.last + 1
    }

    if (lastIndex < decoded.length) {
        append(decoded.substring(lastIndex))
    }
}

/**
 * 快速解码常见命名与数字（十进制与十六进制）类型的 HTML 实体转义字符，委托至 [HtmlUtils]。
 */
internal fun decodeHtmlEntities(input: String): String = HtmlUtils.decodeHtmlEntities(input)
