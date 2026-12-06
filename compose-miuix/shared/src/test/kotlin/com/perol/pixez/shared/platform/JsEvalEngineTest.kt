package com.perol.pixez.shared.platform

import com.perol.pixez.shared.data.model.Illust
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 脚本调用串与结果解码的纯逻辑测试（不触碰 WebView）。
 */
class JsEvalEngineTest {

    private val script = "function eval(illust, index, mime) { return illust.id + '_' + index + '.' + mime; }"

    @Test
    fun `调用串嵌入脚本 作品 JSON 序号与不带点的 mime`() {
        val invocation = JsEvalEngine.buildInvocation(
            script = script,
            illustJson = """{"id":42}""",
            index = 3,
            mime = "png",
        )

        assertTrue(invocation.contains(script), "脚本原文必须原样嵌入")
        assertTrue(invocation.contains("""{"id":42}"""), "作品 JSON 必须作为字面量传入")
        assertTrue(invocation.contains(",3,"), "分页序号必须作为数字传入")
        assertTrue(invocation.contains("\"png\""), "mime 必须以字符串字面量传入")
        assertFalse(invocation.contains("\".png\""), "mime 不得带前导点")
        assertTrue(invocation.contains("return eval(illust,index,mime);"), "必须以契约函数名调用")
    }

    @Test
    fun `调用串转义 JSON 内的行分隔符`() {
        val invocation = JsEvalEngine.buildInvocation(
            script = script,
            illustJson = """{"title":"a b"}""",
            index = 0,
            mime = "jpg",
        )

        assertFalse(invocation.contains('\u2028'), "U+2028 必须被转义，否则脚本语法错误")
        assertTrue(invocation.contains("\\u2028"), "转义后的字面量必须保留")
    }

    @Test
    fun `解码字符串结果`() {
        assertEquals("a.jpg", JsEvalEngine.decodeEvaluateJavascriptResult("\"a.jpg\""))
    }

    @Test
    fun `解码 null undefined 空串与非法输入一律回落`() {
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult(null))
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult(""))
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult("null"))
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult("undefined"))
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult("not-json"))
    }

    @Test
    fun `解码对象与数组结果回落 标量按字面文本返回`() {
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult("""{"a":1}"""))
        assertNull(JsEvalEngine.decodeEvaluateJavascriptResult("[1,2]"))
        assertEquals("123", JsEvalEngine.decodeEvaluateJavascriptResult("123"))
        assertEquals("true", JsEvalEngine.decodeEvaluateJavascriptResult("true"))
    }

    @Test
    fun `作品负载同时提供 snake_case 与 camelCase 字段`() {
        val json = IllustEvalPayload.of(FileNameEvalSettings.sampleIllust())

        assertTrue(json.contains("\"id\":12345678"), "契约点名的 illust.id 必须可读")
        assertTrue(json.contains("\"title\":\"Sample Artwork\""))
        assertTrue(json.contains("\"name\":\"SampleArtist\""), "契约点名的 illust.user.name 必须可读")
        assertTrue(json.contains("\"meta_pages\""), "原始 pixiv 字段名必须保留")
        assertTrue(json.contains("\"metaPages\""), "契约点名的 camelCase 别名必须存在")
        assertTrue(json.contains("\"pageCount\":2"))
        assertTrue(json.contains("\"tags\""))
    }

    @Test
    fun `作品负载转义标题里的行分隔符`() {
        val illust: Illust = FileNameEvalSettings.sampleIllust().copy(title = "a\u2028b")

        val json = IllustEvalPayload.of(illust)

        assertFalse(json.contains('\u2028'))
        assertTrue(json.contains("\\u2028"))
    }
}
