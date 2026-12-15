package com.perol.pixez.shared.network

import com.perol.pixez.shared.data.local.account.Account
import com.perol.pixez.shared.data.model.AccountResponse
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 旧 Flutter 表沿用的无密码占位值，保持非空约束兼容。 */
private const val DEFAULT_PASSWORD_PLACEHOLDER = "no more"

/**
 * 账号凭据存储契约（A-21 抽接口以便测试注入替身）。
 * 实现负责加解密、缓存与持久化。
 */
interface AuthTokenStorage {
    suspend fun getCurrentAccount(): Account?

    suspend fun saveAccount(
        account: AccountResponse,
        password: String = DEFAULT_PASSWORD_PLACEHOLDER,
        deviceToken: String = "",
    )

    suspend fun getAllAccounts(): List<Account>

    suspend fun switchAccount(userId: String): Account

    suspend fun deleteAccount(userId: String)

    /**
     * 按 [userId] 指定账号更新 access_token / refresh_token（token 刷新专用）。
     *
     * 不变量：token 刷新只能经本方法回写——刷新结果只写回发起刷新的账号，
     * 防止刷新网络往返期间切换活跃账号导致的跨账号凭证污染（CONTEXT.md §2）。
     */
    suspend fun updateTokensForUser(userId: String, accessToken: String, refreshToken: String)

    /**
     * 将指定账号的凭证置为失效：清空 access/refresh token 并保留账号轮廓。
     *
     * 用于确认 refresh_token 已被吊销/无法解密后的 fail-fast 清理；调用方随后应提示重新登录。
     */
    suspend fun invalidateCredentials(userId: String)

    /**
     * 将指定账号的 access_token 置空、保留 refresh_token（软失效）。
     *
     * 用于「刷新被服务端拒绝，但 refresh_token 未必真死」（服务端抖动、并发轮换竞态）的场景：
     * 清空 access_token 让网络层不再发送失效 Bearer（退化为匿名访问，而不是每个请求都 401 后
     * 反复发起注定失败的刷新），保留 refresh_token 供下次启动静默恢复登录态。
     * 与 [invalidateCredentials] 的区别是不清 refresh_token，账号仍可自愈。
     */
    suspend fun expireAccessToken(userId: String)

    suspend fun updateCurrentAccount(transform: suspend (Account?) -> Account?)

    suspend fun clear()
}

// 与跨客户端的刷新锁分离。只串行化本地提交和状态发布，登录、切号、登出无需等待网络。
private val accountCommitMutex = Mutex()

internal suspend fun <T> withAccountCommit(block: suspend () -> T): T = accountCommitMutex.withLock {
    currentCoroutineContext().ensureActive()
    val result = withContext(NonCancellable) { block() }
    currentCoroutineContext().ensureActive()
    result
}

internal suspend fun AuthTokenStorage.accountFor(userId: String?): Account? {
    val current = getCurrentAccount()
    if (userId == null || current?.user_id == userId) return current
    return getAllAccounts().firstOrNull { it.user_id == userId }
}

/** 比较发起刷新时的账号快照，允许同时修改与登录无关的用户资料。 */
internal fun Account.hasSameCredentialsAs(previous: Account): Boolean =
    id == previous.id && user_id == previous.user_id &&
        access_token == previous.access_token && refresh_token == previous.refresh_token
