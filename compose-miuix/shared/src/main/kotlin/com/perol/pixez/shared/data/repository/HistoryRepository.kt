package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.db.SqlDriver
import com.perol.pixez.shared.data.local.illustpersist.IllustPersistDatabase
import com.perol.pixez.shared.data.local.illustpersist.Illustpersist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

import com.perol.pixez.shared.data.model.Illust
import kotlinx.datetime.Clock

/**
 * 插画浏览历史仓库：封装对 `illustpersist.db` 的记录、查询与清理。
 */
class HistoryRepository(
    driver: SqlDriver,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val queries = IllustPersistDatabase(driver).illustPersistQueries

    /**
     * 浏览、删除、清空与导入共用同一写锁：删除旧行和插入新行必须作为一个完整去重操作串行执行，
     * 否则同一作品的并发写入会在各自的删除之后重复插入，留下多条历史。
     */
    private val writeMutex = Mutex()

    /**
     * 写入一条插画浏览历史。
     * 若该作品已存在历史记录，则更新其时间并前置到最新位置。
     */
    suspend fun insert(illust: Illust) = withContext(Dispatchers.IO) {
        // medium 恒非空，历史封面统一用该尺寸，与列表卡片保持同一档位。
        val pictureUrl = illust.imageUrls.medium
        writeMutex.withLock {
            val now = nowMillis()
            queries.transaction {
                queries.deleteByIllustId(illust.id)
                queries.insertHistory(
                    illust_id = illust.id,
                    user_id = illust.user.id,
                    picture_url = pictureUrl,
                    title = illust.title,
                    user_name = illust.user.name,
                    time = now,
                )
            }
        }
    }

    /**
     * 查询浏览历史，按时间降序排列（最新浏览排在最前）。
     *
     * 数据库操作在 [Dispatchers.IO] 中执行，调用方无需自行切换调度器。
     *
     * @param limit 最大返回条数，防止一次性加载过多历史记录导致内存/卡顿问题。
     */
    suspend fun getAll(limit: Long = HISTORY_QUERY_LIMIT): List<HistoryItem> = withContext(Dispatchers.IO) {
        queries.selectAll(limit.coerceAtLeast(0L)).executeAsList().map { it.toHistoryItem() }
    }

    /**
     * 删除指定主键的历史记录。
     *
     * 使用自增主键 [id] 而非 [illust_id]，避免同作品多次浏览时误删多条记录。
     * 数据库操作在 [Dispatchers.IO] 中执行，调用方无需自行切换调度器。
     */
    suspend fun deleteById(id: Long) = withContext(Dispatchers.IO) {
        writeMutex.withLock { queries.deleteById(id) }
    }

    /**
     * 清空全部浏览历史。
     *
     * 数据库操作在 [Dispatchers.IO] 中执行，调用方无需自行切换调度器。
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        writeMutex.withLock { queries.deleteAll() }
    }

    /**
     * 导入时批量替换浏览历史。
     *
     * 先清空旧记录，再按导入数据重新写入，避免重复记录与主键冲突。
     * 操作在 [Dispatchers.IO] 中执行并在事务内完成。
     */
    suspend fun replaceAll(items: List<HistoryItem>) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            queries.transaction {
                queries.deleteAll()
                items.forEach { item ->
                    queries.insertOrReplace(
                        id = item.id,
                        illust_id = item.illustId,
                        user_id = item.userId,
                        picture_url = item.pictureUrl,
                        title = item.title,
                        user_name = item.userName,
                        time = item.time,
                    )
                }
            }
        }
    }

    /**
     * 将数据库行转换为对外模型。
     */
    private fun Illustpersist.toHistoryItem(): HistoryItem = HistoryItem(
        id = id,
        // 数据库中 illust_id/user_id 以 INTEGER 存储，SQLite 最大可存 64 位有符号整数，
        // 保持 Long 避免转 Int 时对大号 ID 产生截断/溢出。
        illustId = illust_id,
        userId = user_id,
        pictureUrl = picture_url,
        title = title,
        userName = user_name,
        time = time,
    )
}

/**
 * 浏览历史展示模型，仅包含 UI 所需的字段。
 * 字段名与旧 Flutter `IllustPersist` 的 JSON 序列化键保持一致。
 */
@Serializable
data class HistoryItem(
    @SerialName("id") val id: Long,
    // illust_id/user_id 在 SQLite 中以 64 位 INTEGER 存储，保持 Long 避免转 Int 时溢出。
    @SerialName("illust_id") val illustId: Long,
    @SerialName("user_id") val userId: Long,
    @SerialName("picture_url") val pictureUrl: String,
    @SerialName("title") val title: String?,
    @SerialName("user_name") val userName: String?,
    @SerialName("time") val time: Long,
)
