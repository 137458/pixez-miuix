package com.perol.pixez.shared.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * 跨平台 DeepLink 解析测试：可信 OAuth 回调、任意 URL 的 code 注入拒绝、
 * 作品/画师链接与纯数字 ID 的解析边界（含 Long 化后的符号守卫）。
 */
class DeepLinkParserTest {

    // ---------- OAuth code 可信来源 ----------

    @Test
    fun `pixez scheme 的 account host 提取 OAuth code`() {
        val parsed = DeepLinkParser.parse("pixez://account?code=abc123")
        assertIs<ParsedDeepLink.OAuthLogin>(parsed)
        assertEquals("abc123", parsed.code)
    }

    @Test
    fun `pixiv net 官方回调路径提取 OAuth code`() {
        val parsed = DeepLinkParser.parse("https://www.pixiv.net/users/auth/pixiv/callback?code=xyz")
        assertIs<ParsedDeepLink.OAuthLogin>(parsed)
        assertEquals("xyz", parsed.code)
    }

    @Test
    fun `混排文本中携带可信 OAuth 链接时提取 code`() {
        val parsed = DeepLinkParser.parse("请复制此链接完成登录 pixez://account?code=mix999 谢谢")
        assertIs<ParsedDeepLink.OAuthLogin>(parsed)
        assertEquals("mix999", parsed.code)
    }

    @Test
    fun `回调链接位于分享文本开头时授权码不包含后续文案`() {
        assertEquals(
            ParsedDeepLink.OAuthLogin("first+code"),
            DeepLinkParser.parse("pixez://account?code=first%2Bcode 请返回应用"),
        )
    }

    @Test
    fun `混排文本与独立链接只识别回调路径本身的查询参数`() {
        val callback = "https://www.pixiv.net/users/auth/pixiv/callback"
        for (url in listOf("$callback/help?code=123", "$callback#section?code=123", "pixez://account.help?code=123")) {
            assertNull(DeepLinkParser.parse(url), url)
            assertNull(DeepLinkParser.parse("分享 $url 结束"), url)
        }
        assertEquals(
            ParsedDeepLink.OAuthLogin("valid"),
            DeepLinkParser.parse("分享 $callback?code=valid#section?code=other 结束"),
        )
    }

    @Test
    fun `混排文本中的 OAuth code 必须来自可信回调链接本身`() {
        assertNull(
            DeepLinkParser.parse(
                "登录 https://www.pixiv.net/users/auth/pixiv/callback?state=ok " +
                    "https://evil.example/?code=attacker",
            ),
        )

        val parsed = DeepLinkParser.parse(
            "登录 https://www.pixiv.net/users/auth/pixiv/callback?code=trusted123 " +
                "https://evil.example/?code=attacker",
        )
        assertIs<ParsedDeepLink.OAuthLogin>(parsed)
        assertEquals("trusted123", parsed.code)
    }

    @Test
    fun `任意 host 的 code 参数不触发 OAuth 登录（防注入）`() {
        assertNull(DeepLinkParser.parse("pixez://evil.com?code=X"))
        assertNull(DeepLinkParser.parse("https://evil.com/?code=X"))
        assertNull(DeepLinkParser.parse("看看这个 https://evil.com/?code=X 好东西"))
    }

    @Test
    fun `pixiv net 非 callback 路径的 code 不触发 OAuth 登录`() {
        val parsed = DeepLinkParser.parse("https://www.pixiv.net/other/page?code=X")
        assertIsNullOrNotOAuth(parsed)
    }

    @Test
    fun `第三方域查询参数夹带 callback 字样不触发 OAuth 登录或剪贴板预筛`() {
        val smuggled = "https://evil.com/?r=pixiv.net/users/auth/pixiv/callback&code=X"
        assertIsNullOrNotOAuth(DeepLinkParser.parse(smuggled))
        assertFalse(DeepLinkParser.looksLikeLink(smuggled))

        val smuggledFull = "https://evil.com/?r=https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback&code=X"
        assertIsNullOrNotOAuth(DeepLinkParser.parse(smuggledFull))
        assertFalse(DeepLinkParser.looksLikeLink(smuggledFull))
    }

    @Test
    fun `非 HTTPS 或 pixiv me 域名的 callback 路径不触发 OAuth 登录`() {
        assertIsNullOrNotOAuth(DeepLinkParser.parse("http://www.pixiv.net/users/auth/pixiv/callback?code=X"))
        assertIsNullOrNotOAuth(DeepLinkParser.parse("https://pixiv.me/users/auth/pixiv/callback?code=X"))
    }

    @Test
    fun `app-api pixiv net 官方回调路径提取 OAuth code`() {
        val parsed = DeepLinkParser.parse("https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback?code=app123")
        assertIs<ParsedDeepLink.OAuthLogin>(parsed)
        assertEquals("app123", parsed.code)
    }

    private fun assertIsNullOrNotOAuth(parsed: ParsedDeepLink?) {
        if (parsed is ParsedDeepLink.OAuthLogin) {
            throw AssertionError("非 callback 路径不应触发 OAuth 登录: $parsed")
        }
    }

    // ---------- 作品 / 画师 / 纯数字 ----------

    @Test
    fun `artworks 链接解析作品 ID`() {
        val parsed = DeepLinkParser.parse("https://www.pixiv.net/artworks/123456")
        assertIs<ParsedDeepLink.IllustDetail>(parsed)
        assertEquals(123456L, parsed.illustId)
    }

    @Test
    fun `混排文本中的作品 ID 解析`() {
        val parsed = DeepLinkParser.parse("快看这张图 https://www.pixiv.net/artworks/987654 很棒")
        assertIs<ParsedDeepLink.IllustDetail>(parsed)
        assertEquals(987654L, parsed.illustId)
    }

    @Test
    fun `users 链接解析画师 ID`() {
        val parsed = DeepLinkParser.parse("pixiv://users/11451")
        assertIs<ParsedDeepLink.UserDetail>(parsed)
        assertEquals(11451L, parsed.userId)
    }

    @Test
    fun `6 到 10 位纯数字视为作品 ID`() {
        val parsed = DeepLinkParser.parse("123456")
        assertIs<ParsedDeepLink.IllustDetail>(parsed)
        assertEquals(123456L, parsed.illustId)
    }

    @Test
    fun `带符号或全零的纯数字串不解析为作品 ID`() {
        assertNull(DeepLinkParser.parse("-123456"))
        assertNull(DeepLinkParser.parse("+123456"))
        assertNull(DeepLinkParser.parse("000000"))
    }

    @Test
    fun `scheme 内 illust 段支持 Long ID`() {
        val parsed = DeepLinkParser.parse("pixez://illust/9999999999")
        assertIs<ParsedDeepLink.IllustDetail>(parsed)
        assertEquals(9999999999L, parsed.illustId)
    }

    // ---------- looksLikeLink：壳层剪贴板预筛（中-5） ----------

    @Test
    fun `artworks illust_id users member php 链接判定为深链`() {
        assertTrue(DeepLinkParser.looksLikeLink("https://www.pixiv.net/artworks/123456"))
        assertTrue(DeepLinkParser.looksLikeLink("https://www.pixiv.net/member_illust.php?illust_id=123456"))
        assertTrue(DeepLinkParser.looksLikeLink("https://www.pixiv.net/users/114514"))
        assertTrue(DeepLinkParser.looksLikeLink("https://www.pixiv.net/member.php?id=114514"))
    }

    @Test
    fun `scheme 前缀判定大小写不敏感`() {
        assertTrue(DeepLinkParser.looksLikeLink("pixiv://users/1"))
        assertTrue(DeepLinkParser.looksLikeLink("PIXEZ://ranking"))
        assertTrue(DeepLinkParser.looksLikeLink("Pixiv://illust/42"))
    }

    @Test
    fun `混排文本中的链接特征判定为深链`() {
        assertTrue(DeepLinkParser.looksLikeLink("快看这张图 https://www.pixiv.net/artworks/987654 很棒"))
        // 与 parse 的 IGNORE_CASE 正则保持一致：大小写变体同样放行
        assertTrue(DeepLinkParser.looksLikeLink("看看 Artworks/123 这张图"))
    }

    @Test
    fun `可信 OAuth 回调链接判定为深链`() {
        assertTrue(DeepLinkParser.looksLikeLink("https://www.pixiv.net/users/auth/pixiv/callback?code=xyz"))
    }

    @Test
    fun `纯数字与任意文本不判定为深链`() {
        // 纯数字作品 ID 不在剪贴板预筛范围（否则任意数字复制都会触发跳转）
        assertFalse(DeepLinkParser.looksLikeLink("123456"))
        assertFalse(DeepLinkParser.looksLikeLink("随便复制的一段话"))
        assertFalse(DeepLinkParser.looksLikeLink("   "))
        assertFalse(DeepLinkParser.looksLikeLink(""))
        assertFalse(DeepLinkParser.looksLikeLink(null))
    }

    @Test
    fun `无数字的链接特征不判定为深链`() {
        // 语义为「值得跑一次 parse」：这些文本 parse 返回 null，预筛不放行
        assertFalse(DeepLinkParser.looksLikeLink("https://www.pixiv.net/artworks/"))
        assertFalse(DeepLinkParser.looksLikeLink("https://www.pixiv.net/users/"))
    }

}

