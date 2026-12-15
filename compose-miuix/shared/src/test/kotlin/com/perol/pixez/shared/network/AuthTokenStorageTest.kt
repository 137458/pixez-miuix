package com.perol.pixez.shared.network

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.LocalDatabases
import com.perol.pixez.shared.data.local.SqlDelightAuthTokenStorage
import com.perol.pixez.shared.data.local.account.AccountDatabase
import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.local.createDriver
import com.perol.pixez.shared.data.repository.AccountRepository
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.OAuthProfileImageUrls
import com.perol.pixez.shared.data.model.OAuthUser
import com.perol.pixez.shared.platform.TokenCipherDefaults
import com.perol.pixez.shared.network.DefaultOAuthClient
import com.perol.pixez.shared.platform.TokenCipherException
import com.perol.pixez.shared.testutil.TestSqlDriverFactory
import io.ktor.client.HttpClient
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 账号凭据存储测试（A-21）：真 SQLDelight 实现 + 内存驱动 + 对称测试加解密，
 * 验证 activeUserId 命中/回退、保存后缓存可见、切换/删除/更新 token/清空与损坏密文 fail-fast 语义。
 */
class AuthTokenStorageTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var storage: AuthTokenStorage
    private var persistedActiveUserId: String? = null

    private fun testEncrypt(plainText: String): String {
        if (plainText.isBlank() || plainText.startsWith(TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX)) return plainText
        return TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX +
            Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))
    }

    private fun testDecrypt(cipherText: String): String {
        if (!cipherText.startsWith(TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX)) return cipherText
        val payload = cipherText.removePrefix(TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX)
        if (payload.isEmpty()) {
            throw TokenCipherException(TokenCipherException.STAGE_DECRYPT, "空密文负载")
        }
        return try {
            val decoded = Base64.getDecoder().decode(payload)
            if (payload == "AAAA") {
                throw TokenCipherException(TokenCipherException.STAGE_DECRYPT, "损坏密文测试负载")
            }
            String(decoded, Charsets.UTF_8)
        } catch (e: TokenCipherException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw TokenCipherException(TokenCipherException.STAGE_DECRYPT, "无效密文 Base64", e)
        }
    }

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        AccountDatabase.Schema.create(driver)
        storage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        )
    }

    @After
    fun tearDown() {
        driver.close()
    }

    private fun response(userId: String, accessToken: String = "at-$userId", refreshToken: String = "rt-$userId") =
        AccountResponse(
            accessToken = accessToken,
            expiresIn = 3600,
            tokenType = "bearer",
            scope = "",
            refreshToken = refreshToken,
            user = OAuthUser(
                profileImageUrls = OAuthProfileImageUrls(px16x16 = "a", px50x50 = "b", px170x170 = "c"),
                id = userId,
                name = "user-$userId",
                account = "acc-$userId",
                mailAddress = "m@$userId",
                isPremium = false,
                xRestrict = 0,
                isMailAuthorized = true,
            ),
        )

    @Test
    fun `saveAccount 后查询可见且字段往返完整`() = runBlocking {
        storage.saveAccount(response("100"), password = "pwd", deviceToken = "dev")

        val current = storage.getCurrentAccount()
        assertEquals("100", current?.user_id)
        assertEquals("pwd", current?.password, "保存后密码应可被本实现读取（加解密对称）")
    }

    @Test
    fun `getCurrentAccount 优先 activeUserId 回退首条`() = runBlocking {
        storage.saveAccount(response("1"))
        storage.saveAccount(response("2"))
        persistedActiveUserId = "2"

        assertEquals("2", storage.getCurrentAccount()?.user_id, "应命中 activeUserId 指定的账号")
    }

    @Test
    fun `switchAccount 切换活跃账号并返回目标`() = runBlocking {
        storage.saveAccount(response("1"))
        storage.saveAccount(response("2"))

        val switched = storage.switchAccount("1")

        assertEquals("1", switched.user_id)
        assertEquals("1", storage.getCurrentAccount()?.user_id)
    }

    @Test
    fun `deleteAccount 删除后回退到剩余账号`() = runBlocking {
        storage.saveAccount(response("1"))
        storage.saveAccount(response("2"))
        storage.switchAccount("2")

        storage.deleteAccount("2")

        assertEquals("1", storage.getCurrentAccount()?.user_id, "删除当前账号后应回退到剩余账号")
    }

    @Test
    fun `updateTokensForUser 只更新令牌不改其余字段`() = runBlocking {
        storage.saveAccount(response("5"))

        storage.updateTokensForUser(userId = "5", accessToken = "new-at", refreshToken = "new-rt")

        val current = storage.getCurrentAccount()
        assertEquals("new-at", current?.access_token)
        assertEquals("new-rt", current?.refresh_token)
        assertEquals("user-5", current?.name, "其余字段不应被改动")
    }

    @Test
    fun `updateCurrentAccount 变换生效`() = runBlocking {
        storage.saveAccount(response("7"))

        storage.updateCurrentAccount { it?.copy(mail_address = "changed@x") }

        assertEquals("changed@x", storage.getCurrentAccount()?.mail_address)
    }

    @Test
    fun `clear 清空全部账号`() = runBlocking {
        storage.saveAccount(response("1"))
        storage.saveAccount(response("2"))

        storage.clear()

        assertNull(storage.getCurrentAccount())
        assertTrue(storage.getAllAccounts().isEmpty())
    }

    @Test
    fun `未保存任何账号时查询返回空`() = runBlocking {
        assertNull(storage.getCurrentAccount())
        assertTrue(storage.getAllAccounts().isEmpty())
    }

    @Test
    fun `解密失败按凭证失效清理保留账号轮廓且密文不再当凭证返回`() = runBlocking {
        storage.saveAccount(response("9"))
        // 直接改库注入损坏密文，模拟系统升级/恢复出厂后平台密钥丢失的持久化状态
        driver.execute(
            null,
            "UPDATE account SET access_token = ?, refresh_token = ?, password = ? WHERE user_id = ?",
            4,
        ) {
            bindString(0, "${TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX}@@not-valid-base64@@")
            bindString(1, "${TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX}AAAA")
            bindString(2, "${TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX}####corrupted####")
            bindString(3, "9")
        }
        // 新建实例绕过内存缓存，从数据库读取损坏行
        val freshStorage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        )

        val account = freshStorage.getCurrentAccount()

        assertEquals("9", account?.user_id, "账号轮廓应保留")
        assertEquals("user-9", account?.name, "账号轮廓应保留")
        assertEquals("", account?.access_token, "损坏密文不得被当作 access_token 原样返回")
        assertEquals("", account?.refresh_token, "损坏密文不得被当作 refresh_token 原样返回")
        // 清理需落库：再次从数据库读取不再触发解密失败，token 保持清空
        val reloaded = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        ).getCurrentAccount()
        assertEquals("", reloaded?.access_token, "清理应落库，重新读取不得再返回损坏密文")
        assertEquals("", reloaded?.refresh_token, "清理应落库，重新读取不得再返回损坏密文")
    }

    @Test
    fun `加密失败走 updateCurrentAccount 写路径中断且原行保留`() = runBlocking {
        storage.saveAccount(response("12"), password = "pwd")
        val failingStorage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = { throw TokenCipherException(TokenCipherException.STAGE_ENCRYPT, "模拟平台加密失败") },
            decryptFn = ::testDecrypt,
        )

        val result = runCatching {
            failingStorage.updateCurrentAccount { it?.copy(name = "renamed", password = "") }
        }

        val thrown = result.exceptionOrNull()
        assertTrue(thrown is TokenCipherException, "updateCurrentAccount 加密失败应上抛 TokenCipherException，实际: $thrown")
        val verify = SqlDelightAuthTokenStorage(
            driver = driver,
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        )
        val original = verify.getCurrentAccount()
        assertEquals("user-12", original?.name, "加密失败时原行不得被覆盖")
        assertEquals("at-12", original?.access_token, "加密失败时原行 token 不得被改动")
        assertEquals("pwd", original?.password, "加密失败时原行密码不得被改动")
    }

    @Test
    fun `加密失败保存中断且明文不落库`() = runBlocking {
        val failingStorage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = { throw TokenCipherException(TokenCipherException.STAGE_ENCRYPT, "模拟平台加密失败") },
            decryptFn = ::testDecrypt,
        )

        val result = runCatching { failingStorage.saveAccount(response("10")) }

        val thrown = result.exceptionOrNull()
        assertTrue(thrown is TokenCipherException, "保存应因加密失败上抛 TokenCipherException，实际: $thrown")
        assertNull(failingStorage.getCurrentAccount(), "保存失败后不应有当前账号")
        // 用默认加解密直接读库，确认明文凭证未落库
        val verify = SqlDelightAuthTokenStorage(
            driver = driver,
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        )
        assertNull(verify.getCurrentAccount(), "加密失败时凭证不得明文落库")
    }

    @Test
    fun `expireAccessToken 基于 TestSqlDriverFactory 实库仅置空指定账号 access_token 并保留 refresh_token 与密码`() = runBlocking {
        val tempRoot = Files.createTempDirectory("pixez-auth-expire-test-").toFile().also { it.deleteOnExit() }
        val factory = TestSqlDriverFactory(tempRoot)
        var fileActiveUserId: String? = null
        val fileDriver = factory.createDriver(LocalDatabases.account)
        try {
            val fileStorage = SqlDelightAuthTokenStorage(
                driver = fileDriver,
                getActiveUserId = { fileActiveUserId },
                setActiveUserId = { fileActiveUserId = it },
                encryptFn = ::testEncrypt,
                decryptFn = ::testDecrypt,
            )
            fileStorage.saveAccount(response("100"), password = "pwd-100", deviceToken = "dev-100")
            fileStorage.saveAccount(response("200"), password = "pwd-200", deviceToken = "dev-200")
            fileStorage.switchAccount("100")

            fileStorage.expireAccessToken("100")
            fileStorage.expireAccessToken("nonexistent")

            val cached100 = fileStorage.getCurrentAccount()
            assertEquals("100", cached100?.user_id)
            assertEquals("", cached100?.access_token, "内存缓存中的 access_token 应立即置空")
            assertEquals("rt-100", cached100?.refresh_token, "软失效必须保留 refresh_token")
            assertEquals("pwd-100", cached100?.password, "软失效不得清空密码")
        } finally {
            factory.closeDriver(fileDriver)
        }

        // 重新打开同一磁盘数据库文件验证落库结果，绕过内存缓存。
        val verifyDriver = factory.createDriver(LocalDatabases.account)
        try {
            val verifyStorage = SqlDelightAuthTokenStorage(
                driver = verifyDriver,
                getActiveUserId = { fileActiveUserId },
                setActiveUserId = { fileActiveUserId = it },
                encryptFn = ::testEncrypt,
                decryptFn = ::testDecrypt,
            )
            val persisted100 = verifyStorage.getCurrentAccount()
            assertEquals("100", persisted100?.user_id)
            assertEquals("", persisted100?.access_token, "磁盘实库中的 access_token 必须已置空")
            assertEquals("rt-100", persisted100?.refresh_token, "磁盘实库中的 refresh_token 必须保留")
            assertEquals("pwd-100", persisted100?.password, "磁盘实库中的密码必须保留")

            val persisted200 = verifyStorage.getAllAccounts().first { it.user_id == "200" }
            assertEquals("at-200", persisted200.access_token, "其他账号 access_token 不得受影响")
            assertEquals("rt-200", persisted200.refresh_token, "其他账号 refresh_token 不得受影响")
            assertEquals("pwd-200", persisted200.password, "其他账号密码不得受影响")
        } finally {
            factory.closeDriver(verifyDriver)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `getAllAccounts 解密失效清理当前账号后同步清空已有内存缓存`() = runBlocking {
        var keyAvailable = true
        val keyLossStorage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = { cipher ->
                if (!keyAvailable && cipher.startsWith(TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX)) {
                    throw TokenCipherException(TokenCipherException.STAGE_DECRYPT, "simulated runtime key loss")
                }
                testDecrypt(cipher)
            },
        )
        keyLossStorage.saveAccount(response("34", accessToken = "at-before-loss", refreshToken = "rt-before-loss"), password = "pwd-34")
        assertEquals("at-before-loss", keyLossStorage.getCurrentAccount()?.access_token, "保存后应正常解密并建立当前账号缓存")
        assertEquals("rt-before-loss", keyLossStorage.getCurrentAccount()?.refresh_token)

        keyAvailable = false
        val sanitized = keyLossStorage.getAllAccounts().single()
        assertEquals("34", sanitized.user_id)
        assertEquals("user-34", sanitized.name, "清理凭证应保留账号轮廓")
        assertEquals("", sanitized.access_token, "列表查询遇到密钥失效必须清空 access_token")
        assertEquals("", sanitized.refresh_token, "列表查询遇到密钥失效必须清空 refresh_token")

        val current = keyLossStorage.getCurrentAccount()
        assertEquals("", current?.access_token, "持久化清理后已有当前账号缓存不得继续返回旧 access_token")
        assertEquals("", current?.refresh_token, "持久化清理后已有当前账号缓存不得继续返回旧 refresh_token")
        assertEquals("34", current?.user_id)
        assertEquals("user-34", current?.name)
        val reloaded = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = ::testDecrypt,
        ).getCurrentAccount()
        assertEquals("", reloaded?.access_token, "清理结果应已持久化，重新打开存储不得再读到旧凭证")
        assertEquals("", reloaded?.refresh_token)
        assertEquals("user-34", reloaded?.name)
    }

    @Test
    fun `getAllAccounts 仅清理损坏的非当前账号时保留当前账号的内存凭据`() = runBlocking {
        storage.saveAccount(response("34", accessToken = "at-34", refreshToken = "rt-34"), password = "pwd-34")
        storage.saveAccount(response("35", accessToken = "at-35", refreshToken = "rt-35"), password = "pwd-35")
        storage.switchAccount("34")
        driver.execute(
            null,
            "UPDATE account SET access_token = ?, refresh_token = ? WHERE user_id = ?",
            3,
        ) {
            bindString(0, TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX + "AAAA")
            bindString(1, TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX + "AAAA")
            bindString(2, "35")
        }

        val accounts = storage.getAllAccounts()
        val damaged = accounts.single { it.user_id == "35" }
        assertEquals("", damaged.access_token, "仅损坏账号的 access_token 应被清空")
        assertEquals("", damaged.refresh_token, "仅损坏账号的 refresh_token 应被清空")
        val current = storage.getCurrentAccount()
        assertEquals("34", current?.user_id)
        assertEquals("at-34", current?.access_token, "同步列表结果不得误清其他正常账号的当前缓存")
        assertEquals("rt-34", current?.refresh_token)
        assertEquals("pwd-34", current?.password)
    }

    @Test
    fun `账号仓库列出已清理凭据后不再向界面暴露旧当前快照`() = runBlocking {
        var keyAvailable = true
        val statefulStorage = SqlDelightAuthTokenStorage(
            driver = driver,
            getActiveUserId = { persistedActiveUserId },
            setActiveUserId = { persistedActiveUserId = it },
            encryptFn = ::testEncrypt,
            decryptFn = { cipher ->
                if (!keyAvailable && cipher.startsWith(TokenCipherDefaults.TOKEN_ENCRYPTION_PREFIX)) {
                    throw TokenCipherException(TokenCipherException.STAGE_DECRYPT, "simulated runtime key loss")
                }
                testDecrypt(cipher)
            },
        )
        val oauthHttp = HttpClient()
        val accountHttp = HttpClient()
        try {
            val repository = AccountRepository(
                oAuthClient = DefaultOAuthClient(oauthHttp),
                tokenStorage = statefulStorage,
                accountClient = accountHttp,
                sessionCache = SessionCache(),
            )
            statefulStorage.saveAccount(
                response("86", accessToken = "access-before-clear", refreshToken = "refresh-before-clear"),
                password = "pwd-86",
            )
            assertEquals("access-before-clear", repository.currentAccount()?.accessToken, "已登录时读取当前账号应同步仓库快照")
            assertEquals("access-before-clear", repository.cachedCurrentAccount()?.accessToken)

            keyAvailable = false
            val listed = repository.getAllAccounts()
            assertEquals("", listed.single().accessToken, "账号列表应返回清理后的空访问令牌")
            assertEquals("", listed.single().refreshToken, "账号列表应返回清理后的空刷新令牌")

            val cached = repository.cachedCurrentAccount()
            assertEquals("", cached?.accessToken, "列表触发凭据清理后仓库缓存的当前访问令牌也必须失效")
            assertEquals("", cached?.refreshToken, "列表触发凭据清理后仓库缓存的当前刷新令牌也必须失效")
            assertEquals(false, cached?.hasCredentials, "清理后的仓库快照不得再被界面视为已登录")
            assertEquals("86", cached?.userId)
            assertEquals("user-86", cached?.name, "失效令牌时仍应保留账号轮廓")
            assertEquals(true, repository.hasCachedAccount)
        } finally {
            oauthHttp.close()
            accountHttp.close()
        }
    }
}
