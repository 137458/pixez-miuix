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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun `关注动态缓存随当前账号隔离`() = runBlocking {
        val settings = SettingsRepository(InMemorySettings()).also {
            it.activeUserId = "101"
        }
        var fetchCount = 0
        val scopedRepository = WidgetRepository(
            driverFactory = TestSqlDriverFactory(File(testRoot, "account-scoped")),
            settingsRepository = settings,
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                fetchCount++
                val illustId = if (settings.activeUserId == "101") 101L else 202L
                listOf(fetchedIllust(id = illustId))
            },
        )

        val firstAccountResult = scopedRepository.getOrFetchWidgetIllust("follow_illust")
        settings.activeUserId = "202"
        val secondAccountResult = scopedRepository.getOrFetchWidgetIllust("follow_illust")

        assertEquals(101L, firstAccountResult?.illust_id)
        assertEquals(202L, secondAccountResult?.illust_id, "切号后必须重新拉取新账号的关注动态")
        assertEquals(2, fetchCount, "每个账号应独立命中自己的关注动态缓存")

        val publicResult = scopedRepository.getOrFetchWidgetIllust("recom")
        settings.activeUserId = "303"
        val sharedPublicResult = scopedRepository.getOrFetchWidgetIllust("recom")

        assertEquals(publicResult?.illust_id, sharedPublicResult?.illust_id, "公共推荐缓存仍应跨账号共享")
        assertEquals(3, fetchCount, "公共推荐在切号后应复用原缓存")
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

    private fun interceptCacheRead(onRead: () -> Unit): SqlDriverFactory {
        val delegate = TestSqlDriverFactory(testRoot)
        return object : SqlDriverFactory {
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
                            onRead()
                        }
                        return real.executeQuery(identifier, sql, mapper, parameters, binders)
                    }
                }
            }

            override fun resolveDatabaseFileName(database: LocalDatabase): String = delegate.resolveDatabaseFileName(database)

            override fun closeDriver(driver: SqlDriver) = delegate.closeDriver(driver)
        }
    }

    @Test
    fun `读取关注动态缓存时切号不能返回旧账号作品或继续请求`() = runBlocking {
        val settings = SettingsRepository(InMemorySettings()).also { it.activeUserId = "101" }
        val db = openDb()
        insertRow(db, null, 42L, "follow_illust|account:101", System.currentTimeMillis())
        db.close()
        var remoteRequests = 0
        val repo = WidgetRepository(
            driverFactory = interceptCacheRead { settings.activeUserId = "202" },
            settingsRepository = settings,
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> remoteRequests++; emptyList() },
        )
        try {
            assertNull(repo.getOrFetchWidgetIllust("follow"))
            assertEquals("202", settings.activeUserId)
            settings.activeUserId = "303"
            assertNull(repo.getOrFetchWidgetIllust("news"))
            assertEquals(0, remoteRequests)
        } finally {
            repo.close()
        }
    }

    @Test
    fun `图片准备期间切换账号或推荐类型时不能发布旧的小组件内容`() = runBlocking {
        val settings = SettingsRepository(InMemorySettings()).also {
            it.activeUserId = "101"
            it.widgetIllustType = "follow"
        }
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = settings,
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> listOf(fetchedIllust(id = 101L)) },
        )
        try {
            val expectedAccount = settings.activeUserId
            val row = repo.getOrFetchWidgetIllust(settings.widgetIllustType)
            assertEquals(101L, row?.illust_id)
            assertTrue(repo.isWidgetRequestCurrent("follow", expectedAccount))
            settings.activeUserId = "202"
            assertFalse(
                repo.isWidgetRequestCurrent(settings.widgetIllustType, expectedAccount),
                "旧账号的图片不能覆盖新账号的结果",
            )

            settings.widgetIllustType = "day"
            val expectedRankingAccount = settings.activeUserId
            settings.widgetIllustType = "week"
            assertFalse(
                repo.isWidgetRequestCurrent("day", expectedRankingAccount),
                "周榜不能显示晚到的日榜图片",
            )
            settings.activeUserId = "303"
            assertTrue(
                repo.isWidgetRequestCurrent(settings.widgetIllustType, expectedRankingAccount),
                "切换账号不影响公共榜单",
            )
        } finally {
            repo.close()
        }
    }

    @Test
    fun `准备小组件图片时切号只重试一次且不发布过期的结果`() = runBlocking {
        val settings = SettingsRepository(InMemorySettings()).also {
            it.activeUserId = "101"
            it.widgetIllustType = "news"
        }
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = settings,
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ -> listOf(fetchedIllust(id = settings.activeUserId!!.toLong())) },
        )
        try {
            val prepared = mutableListOf<Long>()
            val current = repo.prepareWidgetUpdate { row ->
                val id = requireNotNull(row).illust_id
                prepared.add(id)
                if (id == 101L) settings.activeUserId = "202"
                id
            }
            assertEquals(202L, current, "切号后只能提交新账号的图片")
            assertEquals(listOf(101L, 202L), prepared)

            var attempts = 0
            val stale = repo.prepareWidgetUpdate { row ->
                attempts++
                if (attempts <= 2) settings.activeUserId = (202 + attempts).toString()
                requireNotNull(row).illust_id
            }
            assertNull(stale, "重试期间再次切号应丢弃失效结果")
            assertEquals(2, attempts)
        } finally {
            repo.close()
        }
    }

    @Test
    fun `缓存读取期间的取消继续传播且不启动网络刷新`() = runBlocking {
        val cancellingFactory = interceptCacheRead { throw CancellationException("widget cache lookup cancelled") }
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

    @Test
    fun `同类型并发刷新只发起一次拉取且所有等待者得到同一新结果`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        insertRow(db, id = null, illustId = 42L, ctype = "recom", ctime = now - 48 * 60 * 60 * 1000)
        db.close()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                when (fetchCalls.incrementAndGet()) {
                    1 -> {
                        firstStarted.complete(Unit)
                        releaseFirst.await()
                        listOf(fetchedIllust(id = 99L, title = "First refresh"))
                    }
                    else -> {
                        secondStarted.complete(Unit)
                        listOf(fetchedIllust(id = 100L, title = "Second response"))
                    }
                }
            },
        )
        try {
            val first = async { repo.getOrFetchWidgetIllust("") }
            withTimeout(5_000) { firstStarted.await() }
            val second = async { repo.getOrFetchWidgetIllust("recom") }
            val secondFetchedWhileFirstWasRunning = withTimeoutOrNull(500) { secondStarted.await() } != null
            releaseFirst.complete(Unit)
            val results = withTimeout(5_000) { listOf(first.await(), second.await()) }
            assertFalse(secondFetchedWhileFirstWasRunning, "首个同类型刷新尚未结束时，后续刷新不应并行重复拉取网络")
            assertEquals(1, fetchCalls.get(), "共享同一轮刷新结果，而不是让后完成的拉取覆盖前一轮")
            assertEquals(listOf(99L, 99L), results.map { it?.illust_id }, "空白类型和 recom 是同一缓存类型，等待者应得到首轮写入的新结果")
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
            verify.close()
            assertEquals(listOf(99L), rows.map { it.illust_id }, "持久缓存必须与两个调用者收到的结果一致")
            assertEquals("First refresh", rows.single().title)
        } finally {
            releaseFirst.complete(Unit)
            repo.close()
        }
    }

    @Test
    fun `进行中刷新返回空列表时等待者继续拉取并替换过期缓存`() = runBlocking {
        val now = System.currentTimeMillis()
        val db = openDb()
        insertRow(db, id = null, illustId = 42L, ctype = "recom", ctime = now - 48 * 60 * 60 * 1000)
        db.close()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                if (fetchCalls.incrementAndGet() == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    emptyList()
                } else {
                    listOf(fetchedIllust(id = 100L, title = "Retry after empty"))
                }
            },
        )
        try {
            val first = async { repo.getOrFetchWidgetIllust("recom") }
            withTimeout(5_000) { firstStarted.await() }
            val second = async { repo.getOrFetchWidgetIllust("recom") }
            releaseFirst.complete(Unit)
            assertNull(withTimeout(5_000) { first.await() }, "首轮空结果不伪造缓存命中")
            val secondResult = withTimeout(5_000) { second.await() }
            assertEquals(2, fetchCalls.get(), "空结果没有刷新缓存，后续等待者必须自行拉取，不能被永久合并为 null")
            assertEquals(100L, secondResult?.illust_id)
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
            verify.close()
            assertEquals(listOf(100L), rows.map { it.illust_id })
            assertEquals("Retry after empty", rows.single().title)
        } finally {
            releaseFirst.complete(Unit)
            repo.close()
        }
    }

    @Test
    fun `进行中刷新失败后等待者仍可重试成功并持久化`() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                if (fetchCalls.incrementAndGet() == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    throw java.io.IOException("simulated widget network failure")
                } else {
                    listOf(fetchedIllust(id = 200L, title = "Retry after failure"))
                }
            },
        )
        try {
            val first = async { repo.getOrFetchWidgetIllust("recom") }
            withTimeout(5_000) { firstStarted.await() }
            val second = async { repo.getOrFetchWidgetIllust("recom") }
            releaseFirst.complete(Unit)
            assertNull(withTimeout(5_000) { first.await() }, "拉取失败沿用返回 null 的可重试契约")
            val secondResult = withTimeout(5_000) { second.await() }
            assertEquals(2, fetchCalls.get(), "失败不得被合并缓存，也不能永久锁住后续刷新")
            assertEquals(200L, secondResult?.illust_id)
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
            verify.close()
            assertEquals(listOf(200L), rows.map { it.illust_id })
            assertEquals("Retry after failure", rows.single().title)
        } finally {
            releaseFirst.complete(Unit)
            repo.close()
        }
    }

    @Test
    fun `首轮刷新被取消后等待的同类型刷新继续执行并恢复界面数据`() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                if (fetchCalls.incrementAndGet() == 1) {
                    firstStarted.complete(Unit)
                    awaitCancellation()
                } else {
                    listOf(fetchedIllust(id = 300L, title = "After leader cancellation"))
                }
            },
        )
        try {
            val first = launch { assertFailsWith<CancellationException> { repo.getOrFetchWidgetIllust("recom") } }
            withTimeout(5_000) { firstStarted.await() }
            val second = async { repo.getOrFetchWidgetIllust("recom") }
            first.cancelAndJoin()
            assertTrue(first.isCancelled)
            val secondResult = withTimeout(5_000) { second.await() }
            assertEquals(2, fetchCalls.get(), "被取消的首轮没有结果，等待者应成为新的拉取者")
            assertEquals(300L, secondResult?.illust_id)
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
            verify.close()
            assertEquals(listOf(300L), rows.map { it.illust_id })
        } finally {
            firstStarted.complete(Unit)
            repo.close()
        }
    }

    @Test
    fun `取消正在等待的同类型刷新不会中断首轮下载或写入`() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val fetchCalls = AtomicInteger()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { _, _ ->
                if (fetchCalls.incrementAndGet() == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    listOf(fetchedIllust(id = 400L, title = "Leader remains valid"))
                } else {
                    listOf(fetchedIllust(id = 401L, title = "Cancelled waiter must not fetch"))
                }
            },
        )
        try {
            val first = async { repo.getOrFetchWidgetIllust("recom") }
            withTimeout(5_000) { firstStarted.await() }
            val waiter = launch { repo.getOrFetchWidgetIllust("recom") }
            withTimeout(5_000) { waiter.cancelAndJoin() }
            assertTrue(waiter.isCancelled)
            releaseFirst.complete(Unit)
            assertEquals(400L, withTimeout(5_000) { first.await() }?.illust_id)
            assertEquals(1, fetchCalls.get(), "取消等待者不得自行启动第二次拉取或影响首轮")
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectByType("recom").executeAsList()
            verify.close()
            assertEquals(listOf(400L), rows.map { it.illust_id })
            assertEquals("Leader remains valid", rows.single().title)
        } finally {
            releaseFirst.complete(Unit)
            repo.close()
        }
    }

    @Test
    fun `不同类型的小组件刷新互不阻塞并分别持久化`() = runBlocking {
        val recomStarted = CompletableDeferred<Unit>()
        val releaseRecom = CompletableDeferred<Unit>()
        val repo = WidgetRepository(
            driverFactory = TestSqlDriverFactory(testRoot),
            settingsRepository = SettingsRepository(InMemorySettings()),
            tokenStorage = StubAuthTokenStorage,
            remoteFetcher = { type, _ ->
                if (type == "recom") {
                    recomStarted.complete(Unit)
                    releaseRecom.await()
                    listOf(fetchedIllust(id = 500L, title = "Recommend"))
                } else {
                    listOf(fetchedIllust(id = 600L, title = "Ranking"))
                }
            },
        )
        try {
            val recom = async { repo.getOrFetchWidgetIllust("recom") }
            withTimeout(5_000) { recomStarted.await() }
            val ranking = async { repo.getOrFetchWidgetIllust("rank") }
            assertEquals(600L, withTimeout(2_000) { ranking.await() }?.illust_id, "不同缓存类型的刷新不应被串行网络等待阻塞")
            assertFalse(recom.isCompleted, "排名先完成不应使仍在等待网络推荐的刷新被取消或伪造结果")
            releaseRecom.complete(Unit)
            assertEquals(500L, withTimeout(5_000) { recom.await() }?.illust_id)
            val verify = openDb()
            val rows = GlanceIllustPersistDatabase(verify).glanceIllustPersistQueries.selectAll().executeAsList()
            verify.close()
            assertEquals(600L to "rank", rows.first { it.illust_id == 600L }.let { it.illust_id to it.ctype })
            assertEquals(500L to "recom", rows.first { it.illust_id == 500L }.let { it.illust_id to it.ctype })
        } finally {
            releaseRecom.complete(Unit)
            repo.close()
        }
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
