package com.perol.pixez.shared.network

import io.github.aakira.napier.Napier
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.logging.Logger
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/**
 * Ktor HttpClient 通用默认配置收敛点（架构审查 中-11）。
 *
 * 此前超时/重试/日志器/Json 配置在六个构建点重复手写，调参需多处同步且易漂移；
 * 全部构建点（[PixivHttpClient] 的 api/account/download/oauth 客户端、
 * webClient/boardHttpClient、更新检查客户端）统一改引本对象与同文件的超时/重试扩展。
 * 与 [PixivHosts] 同口径：下层 network 所需默认值收敛于此，不反向依赖 ui 层 AppConstants。
 */
object HttpClientDefaults {
    /**
     * API 档位：app-api / OAuth / 图片下载客户端。
     * 整请求 30s、连接 10s、socket 15s。
     */
    const val API_REQUEST_TIMEOUT_MILLIS = 30_000L
    const val API_CONNECT_TIMEOUT_MILLIS = 10_000L
    const val API_SOCKET_TIMEOUT_MILLIS = 15_000L

    /**
     * Web 档位：网页抓取 / 公告板 / 更新检查客户端。
     * 整请求 15s、连接 10s、socket 10s。
     */
    const val WEB_REQUEST_TIMEOUT_MILLIS = 15_000L
    const val WEB_CONNECT_TIMEOUT_MILLIS = 10_000L
    const val WEB_SOCKET_TIMEOUT_MILLIS = 10_000L

    /** 网络层通用重试次数：连接失败或服务端错误时最多重试 2 次（仅幂等方法，见 [isIdempotentMethod]）。 */
    const val MAX_RETRIES = 2

    /**
     * 是否为可安全重试的幂等方法。
     *
     * 收藏、关注、评论、账号编辑与 OAuth token 刷新都是 POST：服务端已落库但返回 5xx 或连接中断时重试会造成重复提交，
     * 因此重试只允许 GET/HEAD。
     */
    fun isIdempotentMethod(method: HttpMethod): Boolean =
        method == HttpMethod.Get || method == HttpMethod.Head

    /**
     * 通用 JSON 配置：忽略未知字段、非法输入取默认值、宽松解析。
     * kotlinx.serialization Json 实例不可变，可跨客户端共享。
     */
    val commonJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    /**
     * Napier 转发的 Ktor 日志器，按 [tag] 区分客户端；
     * 调用方以 LogLevel.INFO 安装，避免打印 Authorization 头或 token 响应体。
     */
    fun napierLogger(tag: String): Logger = object : Logger {
        override fun log(message: String) {
            Napier.d(message, tag = tag)
        }
    }
}

/**
 * 安装 API 档位超时（app-api / OAuth / 图片下载客户端），数值见 [HttpClientDefaults]。
 */
fun HttpClientConfig<*>.apiTimeouts() {
    install(HttpTimeout) {
        requestTimeoutMillis = HttpClientDefaults.API_REQUEST_TIMEOUT_MILLIS
        connectTimeoutMillis = HttpClientDefaults.API_CONNECT_TIMEOUT_MILLIS
        socketTimeoutMillis = HttpClientDefaults.API_SOCKET_TIMEOUT_MILLIS
    }
}

/**
 * 安装 Web 档位超时（网页抓取 / 公告板 / 更新检查客户端），数值见 [HttpClientDefaults]。
 */
fun HttpClientConfig<*>.webTimeouts() {
    install(HttpTimeout) {
        requestTimeoutMillis = HttpClientDefaults.WEB_REQUEST_TIMEOUT_MILLIS
        connectTimeoutMillis = HttpClientDefaults.WEB_CONNECT_TIMEOUT_MILLIS
        socketTimeoutMillis = HttpClientDefaults.WEB_SOCKET_TIMEOUT_MILLIS
    }
}

/**
 * 安装网络层通用重试：连接失败或服务端错误时最多重试 [HttpClientDefaults.MAX_RETRIES] 次。
 *
 * 重试限定在 [HttpClientDefaults.isIdempotentMethod] 允许的幂等方法上，避免 POST 写操作重复提交。
 */
fun HttpClientConfig<*>.defaultRetry() {
    install(HttpRequestRetry) {
        maxRetries = HttpClientDefaults.MAX_RETRIES
        retryIf { request, response ->
            HttpClientDefaults.isIdempotentMethod(request.method) && response.status.value in 500..599
        }
        retryOnExceptionIf { request, cause ->
            HttpClientDefaults.isIdempotentMethod(request.method) && cause.isRetryableFailure()
        }
    }
}

/**
 * 与 Ktor 默认 [HttpRequestRetry] 异常口径一致：超时与取消不重试。
 *
 * Ktor 的同名判定是插件内部私有扩展，这里按同一语义复刻，避免把超时当成可重试失败而放大等待。
 */
private fun Throwable.isRetryableFailure(): Boolean {
    // 与 kotlinx unwrapCancellationException 同语义：取消异常若包着真实失败，按内层判定。
    val cause = if (this is CancellationException) this.cause ?: this else this
    return cause !is CancellationException &&
        cause !is HttpRequestTimeoutException &&
        cause !is ConnectTimeoutException &&
        cause !is SocketTimeoutException
}
