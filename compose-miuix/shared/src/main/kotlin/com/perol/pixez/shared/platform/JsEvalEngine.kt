package com.perol.pixez.shared.platform

import android.webkit.WebView
import com.perol.pixez.shared.data.model.Illust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.coroutines.resume

/**
 * 脚本文件名求值引擎抽象。
 *
 * 契约（与上游 Flutter 版一致）：
 * - 脚本形如 `function eval(illust, index, mime) { return <string>; }`；
 * - [illustJson] 为作品完整 JSON（snake_case 原始字段 + camelCase 别名，见 [IllustEvalPayload]）；
 * - [index] 为分页序号（从 0 起）；
 * - [mime] 为**不带前导点**的扩展名（jpg / png / gif / zip）；
 * - 返回值即最终文件名（含扩展名）：**不追加扩展名、不过滤非法字符**，与上游保持一致。
 *
 * 风险提示：返回值不会被清洗，含 `/`、`..` 或控制字符时会在保存阶段被
 * [FileNamePolicy.requireSafeBaseName] 拒绝，表现为下载失败而非静默改名。
 * 这是与上游一致的行为，此处只在 KDoc 标注，不做兜底改写。
 *
 * 用 `fun interface` 抽象，便于单测注入替身；生产实现见 [WebViewJsNameEvaluator]。
 */
fun interface JsNameEvaluator {
    suspend fun eval(illustJson: String, script: String, index: Int, mime: String): String?
}

/**
 * 脚本调用与结果解码的纯逻辑（不触碰 Android API，可在 JVM 单测中直接断言）。
 */
object JsEvalEngine {

    /** 脚本必须声明的函数名。 */
    const val EVAL_FUNCTION_NAME: String = "eval"

    /** WebView 单次求值超时：脚本死循环时不得挂死下载流程。 */
    const val EVAL_TIMEOUT_MS: Long = 5_000L

    /**
     * 生成交给 `WebView.evaluateJavascript` 执行的表达式。
     *
     * 用户脚本被包进一个普通（非严格模式）函数体，因此 `function eval(...) {}`
     * 这类声明合法，并遮蔽全局 `eval`；随后以 `(illust, index, mime)` 调用它。
     * 脚本抛异常时返回 `null`（由调用方回落模板），不把异常文本泄漏成文件名。
     */
    fun buildInvocation(script: String, illustJson: String, index: Int, mime: String): String {
        val illustLiteral = escapeForScriptLiteral(illustJson)
        val mimeLiteral = escapeForScriptLiteral(JsonPrimitive(mime).toString())
        return buildString {
            append("(function(){")
            append("var __pixezResult=null;")
            append("try{")
            append("__pixezResult=(function(illust,index,mime){")
            append("\n")
            append(script)
            append("\n;return ")
            append(EVAL_FUNCTION_NAME)
            append("(illust,index,mime);")
            append("})(")
            append(illustLiteral)
            append(",")
            append(index)
            append(",")
            append(mimeLiteral)
            append(");")
            append("}catch(e){__pixezResult=null;}")
            append("if(__pixezResult===null||__pixezResult===undefined){return null;}")
            append("return (typeof __pixezResult==='string')?__pixezResult:String(__pixezResult);")
            append("})()")
        }
    }

    /**
     * 解码 `evaluateJavascript` 回调值。
     *
     * WebView 回传的是 JSON 文本：字符串带引号、`null`/`undefined` 为 `null`。
     * 非字符串标量（数字/布尔）按其字面文本返回；对象/数组/无法解析的值一律返回 `null`，
     * 由调用方回落模板。
     */
    fun decodeEvaluateJavascriptResult(raw: String?): String? {
        val text = raw?.trim() ?: return null
        if (text.isEmpty() || text == "null" || text == "undefined") return null
        val element = runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: return null
        return when (element) {
            is JsonNull -> null
            // 非字符串标量只接受合法 JSON 字面量（数字 / true / false）；
            // 宽松解析会把裸词（如 "not-json"）当成标量，这类非法输入一律回落模板。
            is JsonPrimitive -> when {
                element.isString -> element.content
                element.content == "true" || element.content == "false" -> element.content
                element.content.toDoubleOrNull() != null -> element.content
                else -> null
            }
            else -> null
        }
    }
}

/**
 * 生产实现：Android [WebView] + `evaluateJavascript`。
 *
 * WebView 的创建、`evaluateJavascript` 与 `destroy` 全部在主线程执行；
 * 引擎不可用（无 applicationContext）或超时/异常时返回 `null`，调用方回落模板。
 */
object WebViewJsNameEvaluator : JsNameEvaluator {

    override suspend fun eval(illustJson: String, script: String, index: Int, mime: String): String? {
        val context = BrowserLauncherContext.applicationContext ?: return null
        val invocation = JsEvalEngine.buildInvocation(script, illustJson, index, mime)
        return withContext(Dispatchers.Main.immediate) {
            var webView: WebView? = null
            try {
                withTimeoutOrNull(JsEvalEngine.EVAL_TIMEOUT_MS) {
                    suspendCancellableCoroutine<String?> { continuation ->
                        val view = WebView(context)
                        webView = view
                        view.settings.javaScriptEnabled = true
                        view.evaluateJavascript(invocation) { raw ->
                            if (continuation.isActive) {
                                continuation.resume(JsEvalEngine.decodeEvaluateJavascriptResult(raw))
                            }
                        }
                    }
                }
            } finally {
                runCatching { webView?.destroy() }
            }
        }
    }
}

/**
 * 作品 JSON 负载：脚本里的 `illust` 参数。
 *
 * 以模型序列化结果为准（字段名与 pixiv API 的 snake_case 一致），
 * 并为每个 snake_case 键补一份 camelCase 别名，使契约里点名的 `metaPages` 等写法同样可读。
 */
object IllustEvalPayload {

    private val json = Json { encodeDefaults = true }

    /** 生成可直接嵌入脚本的 JSON 文本。 */
    fun of(illust: Illust): String {
        val encoded = json.encodeToString(Illust.serializer(), illust)
        val element = Json.parseToJsonElement(encoded)
        return escapeForScriptLiteral(withCamelCaseAliases(element).toString())
    }

    private fun withCamelCaseAliases(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> buildJsonObject {
            element.forEach { (key, value) ->
                val aliased = withCamelCaseAliases(value)
                put(key, aliased)
                val camel = snakeToCamel(key)
                if (camel != key && !element.containsKey(camel)) put(camel, aliased)
            }
        }
        is JsonArray -> JsonArray(element.map { withCamelCaseAliases(it) })
        else -> element
    }

    private fun snakeToCamel(key: String): String {
        if (!key.contains('_')) return key
        val builder = StringBuilder(key.length)
        var upperNext = false
        key.forEach { ch ->
            if (ch == '_') {
                upperNext = true
            } else {
                builder.append(if (upperNext) ch.uppercaseChar() else ch)
                upperNext = false
            }
        }
        return builder.toString()
    }
}

/**
 * JSON 文本在 ES5 里不能直接含 U+2028 / U+2029（会被当成行终止符），
 * 嵌入脚本前统一转义。
 */
private fun escapeForScriptLiteral(jsonText: String): String =
    jsonText.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
