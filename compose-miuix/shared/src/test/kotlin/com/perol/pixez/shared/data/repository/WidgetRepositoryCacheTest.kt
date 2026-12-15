package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.perol.pixez.shared.data.local.DriverFactory
import com.perol.pixez.shared.data.local.LocalDatabase
import com.perol.pixez.shared.data.local.SqlDriverFactory
import com.perol.pixez.shared.data.local.LocalDatabases
import com.perol.pixez.shared.data.local.account.Account
import com.perol.pixez.shared.data.local.glanceillustpersist.GlanceIllustPersistDatabase
import com.perol.pixez.shared.data.model.AccountResponse
import com.perol.pixez.shared.data.model.Illust
import com.perol.pixez.shared.data.model.IllustProfileImageUrls
import com.perol.pixez.shared.data.model.IllustUser
import com.perol.pixez.shared.data.model.ImageUrls
import com.perol.pixez.shared.data.model.MetaSinglePage
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.AuthTokenStorage
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.testutil.TestSqlDriverFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 小组件缓存策略测试：
 * 1. selectByType 按 ctime 倒序返回最新行（修复旧实现取最旧行导致缓存永不刷新）；
 * 2. deleteByType 仅清理同类型行；
 * 3. 未过期缓存直接返回且不触发网络拉取。
 */
class WidgetRepositoryCacheTest {

    private lateinit var testRoot: File
    private lateinit var repository: WidgetRepository

    @Before
    fun setUp() {
        testRoot = File(System.getProperty("java.io.tmpdir"), "widget-cache-test-${System.nanoTime()}")
        testRoot.mkdirs()
        repository = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
        )
    }

    @After
    fun tearDown() {
        testRoot.deleteRecursively()
    }

    private fun openDb(): JdbcSqliteDriver =
        JdbcSqliteDriver("jdbc:sqlite:${File(File(testRoot, "databases"), LocalDatabases.glanceIllustPersist.fileName).absolutePath}")

    private fun insertRow(db: JdbcSqliteDriver, id: Long?, illustId: Long, ctype: String, ctime: Long) {
        GlanceIllustPersistDatabase(db).glanceIllustPersistQueries.insertOrReplace(
            id = id,
            illust_id = illustId,
            user_id = 1L,
            picture_url = "p",
            title = "t",
            user_name = "u",
            ctype = ctype,
            original_url = "o",
            large_url = "l",
            ctime = ctime,
        )
    }

    @Test
    fun `selectByType 按 ctime 倒序返回最新缓存行`() {
        val db = openDb()
        insertRow(db, id = null, illustId = 1L, ctype = "recom", ctime = 100)
        insertRow(db, id = null, illustId = 2L, ctype = "recom", ctime = 300)
        insertRow(db, id = null, illustId = 3L, ctype = "recom", ctime = 200)

        val rows = GlanceIllustPersistDatabase(db).glanceIllustPersistQueries.selectByType("recom").executeAsList()

        assertEquals(listOf(2L, 3L, 1L), rows.map { it.illust_id }, "ctime 倒序：最新行排最前，firstOrNull 即最新缓存")
        db.close()
    }

    @Test
    fun `deleteByType 仅清理同类型行`() {
        val db = openDb()
        insertRow(db, id = null, illustId = 1L, ctype = "recom", ctime = 100)
        insertRow(db, id = null, illustId = 2L, ctype = "recom", ctime = 200)
        insertRow(db, id = null, illustId = 3L, ctype = "rank", ctime = 300)

        GlanceIllustPersistDatabase(db).glanceIllustPersistQueries.deleteByType("recom")

        val remain = GlanceIllustPersistDatabase(db).glanceIllustPersistQueries.selectAll().executeAsList()
        assertEquals(listOf(3L), remain.map { it.illust_id }, "其他类型的缓存行不应被清理")
        db.close()
    }

    @Test
    fun `未过期缓存直接返回且不触发网络拉取`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        insertRow(db, id = null, illustId = 42L, ctype = "recom", ctime = now)
        db.close()

        val result = repository.getOrFetchWidgetIllust("recom")

        assertEquals(42L, result?.illust_id, "未过期缓存应直接命中且无需网络拉取")
    }

    @Test
    fun `同类型新旧行共存时返回最新一行`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        // 旧行（过期）与新行并存：命中判断取最新行 ctime，未过期则直接返回新行
        insertRow(db, id = null, illustId = 1L, ctype = "recom", ctime = now - 48 * 60 * 60 * 1000)
        insertRow(db, id = null, illustId = 2L, ctype = "recom", ctime = now)
        db.close()

        val result = repository.getOrFetchWidgetIllust("recom")

        assertEquals(2L, result?.illust_id, "应返回 ctime 最新的缓存行")
        assertTrue(result != null)
    }

    @Test
    fun `fetchFromRemote 遭遇 CancellationException 时向上传播而不吞成 null`(): Unit = runBlocking {
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> throw CancellationException("widget refresh cancelled") },
        )

        assertFailsWith<CancellationException> {
            repo.getOrFetchWidgetIllust("recom")
        }
    }

    @Test
    fun `传入共享 tokenStorage 时直接复用该实例`(): Unit = runBlocking {
        var capturedStorage: AuthTokenStorage? = null
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, storage ->
                capturedStorage = storage
                emptyList()
            },
        )

        repo.getOrFetchWidgetIllust("recom")

        assertSame(StubAuthTokenStorage, capturedStorage)
    }

    private fun fetchedIllust(
        id: Long = 99L,
        title: String = "Fresh Widget",
        userName: String = "Fresh Artist",
    ): Illust = Illust(
        id = id,
        title = title,
        type = "illust",
        imageUrls = ImageUrls(
            squareMedium = "https://example.com/sq_$id.jpg",
            medium = "https://example.com/medium_$id.jpg",
            large = "https://example.com/large_$id.jpg",
        ),
        caption = "fresh caption",
        restrict = 0,
        user = IllustUser(
            id = 7L,
            name = userName,
            account = "fresh_artist",
            profileImageUrls = IllustProfileImageUrls(medium = "https://example.com/avatar.jpg"),
        ),
        tags = emptyList(),
        tools = emptyList(),
        createDate = "2026-12-01T00:00:00+09:00",
        pageCount = 1,
        width = 1000,
        height = 1000,
        sanityLevel = 2,
        xRestrict = 0,
        metaSinglePage = MetaSinglePage(originalImageUrl = "https://example.com/original_$id.jpg"),
        metaPages = emptyList(),
        totalView = 0,
        totalBookmarks = 0,
        isBookmarked = false,
        visible = true,
        isMuted = false,
        illustAIType = 0,
    )

    @Test
    fun `过期缓存的成功刷新会整体替换同类型行并返回新数据`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        insertRow(db, id = null, illustId = 11L, ctype = "recom", ctime = now - 48 * 60 * 60 * 1000)
        insertRow(db, id = null, illustId = 22L, ctype = "rank", ctime = now - 48 * 60 * 60 * 1000)
        db.close()
        val fresh = fetchedIllust(id = 99L, title = "Fresh Persisted", userName = "Artist Fresh")
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> listOf(fresh) },
        )
        val result = repo.getOrFetchWidgetIllust("recom")

        assertEquals(99L, result?.illust_id, "刷新后应返回新写入的最新缓存行")
        assertEquals("Fresh Persisted", result?.title)
        assertEquals("Artist Fresh", result?.user_name)
        assertEquals("recom", result?.ctype)
        assertEquals("https://example.com/medium_99.jpg", result?.picture_url)
        assertEquals("https://example.com/original_99.jpg", result?.original_url)
        assertEquals("https://example.com/large_99.jpg", result?.large_url)

        val verify = openDb()
        val recomRows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
        val rankRows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("rank").executeAsList()
        verify.close()
        assertEquals(listOf(99L), recomRows.map { it.illust_id }, "刷新成功应清理同类型过期行并只保留新页")
        assertEquals(listOf(22L), rankRows.map { it.illust_id }, "其他推荐类型的缓存不得被清理")
        repo.close()
    }

    @Test
    fun `缓存写入失败时返回本次拉取的数据并保留原缓存`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        insertRow(db, id = null, illustId = 42L, ctype = "recom", ctime = now - 48 * 60 * 60 * 1000)
        db.execute(
            null,
            "CREATE TRIGGER reject_widget_cache_insert BEFORE INSERT ON glanceillustpersist " +
                "BEGIN SELECT RAISE(ABORT, 'simulated widget storage failure'); END",
            0,
            null,
        )
        db.close()
        val fresh = fetchedIllust(id = 99L, title = "Fresh In Memory", userName = "Memory Artist")
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> listOf(fresh) },
        )
        val result = repo.getOrFetchWidgetIllust("recom")

        assertEquals(99L, result?.illust_id, "持久化失败必须回退返回本次网络拉取的数据，而不是过期旧行")
        assertEquals("Fresh In Memory", result?.title)
        assertEquals("Memory Artist", result?.user_name)
        assertEquals("recom", result?.ctype)
        assertEquals("https://example.com/medium_99.jpg", result?.picture_url)
        assertEquals("https://example.com/original_99.jpg", result?.original_url)
        assertEquals("https://example.com/large_99.jpg", result?.large_url)

        val verify = openDb()
        val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
        verify.close()
        assertEquals(listOf(42L), rows.map { it.illust_id }, "写入事务失败后应完整保留原有缓存")
        assertEquals("t", rows.single().title)
        repo.close()
    }

    @Test
    fun `缓存读取期间的取消继续传播且不启动网络刷新`() = runBlocking {
        val delegate = TestSqlDriverFactory(testRoot)
        val cancellingFactory = object : SqlDriverFactory {
            override fun createDriver(schema: SqlSchema<QueryResult.Value<Unit>>, fileName: String): SqlDriver {
                val real = delegate.createDriver(schema, fileName)
                return object : SqlDriver by real {
                    override fun <R> executeQuery(
                        identifier: Int?,
                        sql: String,
                        mapper: (SqlCursor) -> QueryResult<R>,
                        parameters: Int,
                        binders: ((SqlPreparedStatement) -> Unit)?,
                    ): QueryResult<R> {
                        if (sql.contains("FROM glanceillustpersist", ignoreCase = true)) {
                            throw CancellationException("widget cache lookup cancelled")
                        }
                        return real.executeQuery(identifier, sql, mapper, parameters, binders)
                    }
                }
            }

            override fun resolveDatabaseFileName(database: LocalDatabase): String = delegate.resolveDatabaseFileName(database)

            override fun closeDriver(driver: SqlDriver) = delegate.closeDriver(driver)
        }
        var remoteRequests = 0
        val repo = WidgetRepository(
            driverFactory = cancellingFactory,
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                remoteRequests++
                listOf(fetchedIllust(id = 99L, title = "Must Not Fetch"))
            },
        )
        try {
            assertFailsWith<CancellationException> {
                repo.getOrFetchWidgetIllust("recom")
            }
        } finally {
            repo.close()
        }
        assertEquals(0, remoteRequests, "缓存读取因取消中止后不得把取消吞成缓存未命中再发起网络请求")
    }

    private object StubAuthTokenStorage : AuthTokenStorage {
        override suspend fun getCurrentAccount(): Account? = null
        override suspend fun saveAccount(account: AccountResponse, password: String, deviceToken: String) {}
        override suspend fun getAllAccounts(): List<Account> = emptyList()
        override suspend fun switchAccount(userId: String): Account = error("unused")
        override suspend fun deleteAccount(userId: String) {}
        override suspend fun updateTokensForUser(userId: String, accessToken: String, refreshToken: String) {}
        override suspend fun invalidateCredentials(userId: String) {}
        override suspend fun expireAccessToken(userId: String) {}
        override suspend fun updateCurrentAccount(transform: suspend (Account?) -> Account?) {}
        override suspend fun clear() {}
    }
}
