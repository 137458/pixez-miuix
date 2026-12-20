package com.perol.pixez.shared.network

import com.perol.pixez.shared.data.model.Account
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.Parameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Pixiv OAuth2 认证客户端契约（A-21 抽接口以便测试注入替身）。
 *
 * 负责：
 * - 生成 PKCE 流程所需的 code_verifier / code_challenge。
 * - 构建 WebView 授权 URL。
 * - 用授权码换取 access_token / refresh_token。
 * - 用 refresh_token 刷新 access_token。
 */
interface OAuthClient {
    val lastCodeVerifier: String?

    fun generatePkcePair(): PkcePair

    fun buildLoginUrl(create: Boolean = false): String

    suspend fun exchangeCodeForToken(code: String, codeVerifier: String? = null): Account

    suspend fun refreshToken(refreshToken: String): Account

    data class PkcePair(
        val codeVerifier: String,
        val codeChallenge: String,
    )
}

/**
 * 默认实现：经 Ktor 调用 Pixiv OAuth 端点。
 */
class DefaultOAuthClient(
    private val httpClient: HttpClient,
) : OAuthClient {
    private val exchangeMutex = Mutex()

    // 浏览器授权回调不携带客户端状态，因此在交换成功前保留唯一待处理 PKCE 对。
    @kotlin.concurrent.Volatile
    private var pendingPkcePair: OAuthClient.PkcePair? = null

    override val lastCodeVerifier: String?
        get() = pendingPkcePair?.codeVerifier

    /**
     * 生成新的 PKCE code_verifier 并计算对应的 code_challenge。
     *
     * 调用后可通过 [lastCodeVerifier] 获取刚生成的 verifier，供 token 交换时使用。
     */
    @OptIn(ExperimentalEncodingApi::class)
    @Synchronized
    override fun generatePkcePair(): OAuthClient.PkcePair {
        pendingPkcePair?.let { return it }
        val verifier = generateCodeVerifier()
        val challenge = sha256(verifier.encodeToByteArray())
        val challengeBase64 = Base64.UrlSafe.encode(challenge).trimEnd { it == '=' }
        return OAuthClient.PkcePair(verifier, challengeBase64).also { pendingPkcePair = it }
    }

    /**
     * 构建用户登录授权 URL，需在 WebView / 浏览器中打开。
     *
     * @param create 是否进入创建账号流程。
     */
    override fun buildLoginUrl(create: Boolean): String {
        val pair = generatePkcePair()
        val base = if (create) {
            "https://app-api.pixiv.net/web/v1/provisional-accounts/create"
        } else {
            "https://app-api.pixiv.net/web/v1/login"
        }
        return "$base?code_challenge=${pair.codeChallenge}&code_challenge_method=S256&client=pixiv-android"
    }

    /**
     * 用授权码换取 token。
     *
     * @param code 从授权回调中提取的 code。
     * @param codeVerifier 与登录 URL 中 challenge 对应的 verifier；
     *                     若为空则优先使用最近记录的 verifier。
     */
    override suspend fun exchangeCodeForToken(
        code: String,
        codeVerifier: String?,
    ): Account = exchangeMutex.withLock {
        val cleanCode = code.trim()
        require(cleanCode.isNotBlank()) { "授权码 code 不能为空。" }

        val targetVerifier = if (!codeVerifier.isNullOrBlank()) {
            codeVerifier.trim()
        } else {
            pendingPkcePair?.codeVerifier
                ?: throw IllegalArgumentException("缺少 code_verifier，无法交换 token。请重新在应用内点击“使用浏览器登录”。")
        }

        // Pixiv 授权码 code 为单次消费凭据，一次性使用正确的 verifier 交换，避免重试作废凭据
        val account = requestTokenWithCode(cleanCode, targetVerifier)
        clearPendingPkcePair(targetVerifier)
        account
    }

    @Synchronized
    private fun clearPendingPkcePair(usedVerifier: String) {
        if (pendingPkcePair?.codeVerifier == usedVerifier) {
            pendingPkcePair = null
        }
    }

    private suspend fun requestTokenWithCode(code: String, verifier: String): Account {
        return httpClient.post("/auth/token") {
            setBody(
                FormDataContent(
                    Parameters.build {
                        append("code", code)
                        append("redirect_uri", PixivOAuthDefaults.REDIRECT_URI)
                        append("grant_type", "authorization_code")
                        append("include_policy", "true")
                        append("client_id", PixivOAuthDefaults.CLIENT_ID)
                        append("client_secret", PixivOAuthDefaults.CLIENT_SECRET)
                        append("code_verifier", verifier)
                    },
                ),
            )
        }.body()
    }

    /**
     * 用 refresh_token 刷新 access_token。
     */
    override suspend fun refreshToken(refreshToken: String): Account {
        val cleanToken = refreshToken.trim()
        require(cleanToken.isNotBlank()) { "Refresh Token 不能为空" }
        return httpClient.post("/auth/token") {
            setBody(
                FormDataContent(
                    Parameters.build {
                        append("client_id", PixivOAuthDefaults.CLIENT_ID)
                        append("client_secret", PixivOAuthDefaults.CLIENT_SECRET)
                        append("grant_type", "refresh_token")
                        append("refresh_token", cleanToken)
                        append("include_policy", "true")
                    },
                ),
            )
        }.body()
    }

    /**
     * 生成 128 位随机 code_verifier。
     *
     * 使用密码学安全随机源，并从 256 种可能值映射到 64 字符集，分布均匀。
     */
    private fun generateCodeVerifier(): String {
        val randomBytes = secureRandomBytes(CODE_VERIFIER_LENGTH)
        return buildString(CODE_VERIFIER_LENGTH) {
            randomBytes.forEach { byte ->
                append(CODE_VERIFIER_CHARS[(byte.toInt() and 0xFF) % CODE_VERIFIER_CHARS.length])
            }
        }
    }

    companion object {
        // PKCE verifier 允许的字符集，长度 128。
        private const val CODE_VERIFIER_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        private const val CODE_VERIFIER_LENGTH = 128
    }
}
