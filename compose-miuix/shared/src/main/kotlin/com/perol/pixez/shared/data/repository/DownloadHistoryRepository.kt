package com.perol.pixez.shared.data.repository

import app.cash.sqldelight.db.SqlDriver
import com.perol.pixez.shared.data.local.task.Task
import com.perol.pixez.shared.data.local.task.TaskDatabase
import com.perol.pixez.shared.data.model.DownloadStatus
import com.perol.pixez.shared.data.model.DownloadTask
import com.perol.pixez.shared.data.model.DownloadTaskHistory
import com.perol.pixez.shared.data.model.Illust
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 把下载任务与作品信息拼成历史记录行；[id] > 0 表示覆盖已有行。
 *
 * 下载状态机与历史仓库共用这一份字段映射，避免「新建任务」与「更新任务」两条路径
 * 对同一行写出不同字段。
 */
internal fun downloadTaskHistoryOf(
    task: DownloadTask,
    illust: Illust,
    id: Long = 0L,
): DownloadTaskHistory = DownloadTaskHistory(
    id = id,
    illustId = task.illustId,
    pageIndex = task.pageIndex,
    title = illust.title,
    userName = illust.user.name,
    remoteUrl = task.remoteUrl,
    fileName = task.fileName,
    status = task.status,
    sanityLevel = illust.sanityLevel,
    userId = illust.user.id,
    medium = illust.imageUrls.medium,
)

/** 重试状态 CAS 切换结果：区分成功、记录已删除与状态已变化，避免错误原因混淆。 */
internal enum class RetryStartResult {
    Started,
    NotFound,
    StatusChanged,
}

/**
 * 下载任务历史仓库：封装对旧 task.db 的读写，支持记录、查询与清理下载历史。
 * 所有公开方法均为 suspend，内部切到 [Dispatchers.IO] 执行，避免阻塞 UI 线程。
 *
 * 复用旧 Flutter 遗留的 `task` 表结构，status 字段映射如下：
 * - Pending = 0
 * - Downloading = 1
 * - Success = 2
 * - Failed = 3
 */
class DownloadHistoryRepository(
    driver: SqlDriver,
) {
    private val queries = TaskDatabase(driver).taskQueries

    /**
     * 所有整行写入串行执行。新建分支的 INSERT 与 last_insert_rowid 必须属于同一不可交错临界区；
     * 多页并发保存时共享连接的 JDBC 驱动可能让两页读到同一个最近行号，后续终态回写就会覆盖同一行并遗留 Downloading。
     */
    private val writeMutex = Mutex()

    /**
     * 保存或更新一条下载任务历史。
     *
     * 新任务传入 id <= 0 时会在事务中插入并取 [last_insert_rowid][lastInsertRowId]；
     * 已有任务传入正 id 时只覆盖现存行，不存在的行不会被重新创建。
     *
     * 不依赖 [remoteUrl] 反查 ID，因此允许同一 URL 产生多条历史记录（重复下载）。
     * 同一仓库实例的并发新建与整行更新在 [writeMutex] 内串行，保证返回的每个新 ID 独占自己的持久化记录。
     * 已有 ID 只更新仍存在的行：历史被删除或清空后，在途任务的迟到终态不得把它重新插入。
     */
    suspend fun saveTask(task: DownloadTaskHistory): DownloadTaskHistory = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            if (task.id > 0) {
                queries.updateById(
                    id = task.id,
                    title = task.title,
                    user_name = task.userName,
                    url = task.remoteUrl,
                    sanity_level = task.sanityLevel?.toLong(),
                    illust_id = task.illustId,
                    user_id = task.userId,
                    status = task.status.toDbValue(),
                    file_name = task.fileName,
                    medium = task.medium,
                )
                task
            } else {
                var newId = 0L
                queries.transaction {
                    queries.insertOrReplace(
                        id = null,
                        title = task.title,
                        user_name = task.userName,
                        url = task.remoteUrl,
                        sanity_level = task.sanityLevel?.toLong(),
                        illust_id = task.illustId,
                        user_id = task.userId,
                        status = task.status.toDbValue(),
                        file_name = task.fileName,
                        medium = task.medium,
                    )
                    newId = queries.lastInsertRowId().executeAsOne()
                }
                task.copy(id = newId)
            }
        }
    }

    /** Transition an existing retry row to Downloading and report whether it succeeded, vanished, or changed status. */
    internal suspend fun markRetryStarted(task: DownloadTaskHistory): RetryStartResult = withContext(Dispatchers.IO) {
        require(task.id > 0L) { "重试必须基于已持久化的下载历史" }
        require(task.status == DownloadStatus.Failed || task.status == DownloadStatus.Success) {
            "只有成功或失败的下载历史可以重试"
        }
        writeMutex.withLock {
            queries.transactionWithResult {
                queries.startRetryById(
                    id = task.id,
                    title = task.title,
                    user_name = task.userName,
                    url = task.remoteUrl,
                    sanity_level = task.sanityLevel?.toLong(),
                    illust_id = task.illustId,
                    user_id = task.userId,
                    expected_status = task.status.toDbValue(),
                    downloading = DownloadStatus.Downloading.toDbValue(),
                    file_name = task.fileName,
                    medium = task.medium,
                )
                if (queries.affectedRows().executeAsOne() > 0L) {
                    RetryStartResult.Started
                } else if (queries.selectStatusById(task.id).executeAsOneOrNull() == null) {
                    RetryStartResult.NotFound
                } else {
                    RetryStartResult.StatusChanged
                }
            }
        }
    }

    /**
     * 将 [DownloadTask] 与作品信息转换为历史记录并保存或更新。
     *
     * 用于下载流程中直接持久化临时任务对象。
     *
     * @param id 已有历史记录 ID；大于 0 时覆盖对应行，否则新增。
     */
    suspend fun saveTask(
        task: DownloadTask,
        illust: Illust,
        id: Long = 0L,
    ): DownloadTaskHistory = saveTask(downloadTaskHistoryOf(task, illust, id))

    /**
     * 查询全部历史记录，按时间倒序排列。
     *
     * @param limit 最大返回条数，防止重度用户数万行历史一次性物化（对齐 HistoryRepository）。
     */
    suspend fun getAllTasks(limit: Long = HISTORY_QUERY_LIMIT): List<DownloadTaskHistory> = withContext(Dispatchers.IO) {
        queries.selectAllPagedDesc(
            value_ = limit.coerceAtLeast(0L),
            value__ = 0L,
        ).executeAsList().map { it.toHistory() }
    }

    /**
     * 按状态查询历史记录。批量重试会改变状态，以 ID 为界翻页，避免跳过或重复处理任务。
     */
    suspend fun getTasksByStatus(
        status: DownloadStatus,
        limit: Long = HISTORY_QUERY_LIMIT,
        maxId: Long = Long.MAX_VALUE,
    ): List<DownloadTaskHistory> = withContext(Dispatchers.IO) {
        queries.selectByStatusPagedDesc(
            status = status.toDbValue(),
            maxId = maxId,
            pageSize = limit.coerceAtLeast(0L),
        ).executeAsList().map { it.toHistory() }
    }

    /** 同一快照查询排队和下载中的任务，避免状态切换让同一条记录出现两次。 */
    suspend fun getActiveTasks(): List<DownloadTaskHistory> = withContext(Dispatchers.IO) {
        queries.selectActive(
            downloading = DownloadStatus.Downloading.toDbValue(),
            pending = DownloadStatus.Pending.toDbValue(),
            pageSize = HISTORY_QUERY_LIMIT,
        ).executeAsList().map { it.toHistory() }
    }

    /**
     * 删除指定 ID 的历史记录。
     */
    suspend fun deleteTask(id: Long) = withContext(Dispatchers.IO) {
        queries.deleteById(id)
    }

    /** 只清理成功记录。在同一事务内读取本次删除行数，避免列表上限或并发写入影响结果。 */
    suspend fun clearCompleted(): Boolean = withContext(Dispatchers.IO) {
        queries.transactionWithResult {
            queries.deleteByStatus(DownloadStatus.Success.toDbValue())
            queries.affectedRows().executeAsOne() > 0L
        }
    }

    /**
     * 清空全部下载历史。
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        queries.deleteAll()
    }

    /**
     * 将数据库 [Task] 行转换为对外模型。
     */
    private fun Task.toHistory(): DownloadTaskHistory = DownloadTaskHistory(
        id = id,
        illustId = illust_id,
        pageIndex = parsePageIndexFromName(file_name)
            ?: parsePageIndexFromName(url)
            ?: 0,
        title = title,
        userName = user_name,
        remoteUrl = url,
        fileName = file_name,
        status = status.toDownloadStatus(),
        sanityLevel = sanity_level?.toInt(),
        userId = user_id,
        medium = medium,
    )

    /**
     * 从保存文件名或原图 URL 文件名中提取页码。
     *
     * 常规文件名优先；脚本自定义名缺少页码时回退到原图 URL。
     */
    private fun parsePageIndexFromName(value: String): Int? {
        val leafName = value
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBefore('?')
            .substringBefore('#')
        val nameWithoutExtension = leafName.substringBeforeLast('.', leafName)
        val pageMarkerIndex = nameWithoutExtension.lastIndexOf("_p")
        if (pageMarkerIndex < 0) return null
        return nameWithoutExtension
            .substring(pageMarkerIndex + 2)
            .toIntOrNull()
            ?.takeIf { it >= 0 }
    }

    /**
     * 将 [DownloadStatus] 映射为数据库存储数值。
     */
    private fun DownloadStatus.toDbValue(): Long = when (this) {
        DownloadStatus.Pending -> 0L
        DownloadStatus.Downloading -> 1L
        DownloadStatus.Success -> 2L
        DownloadStatus.Failed -> 3L
    }

    /**
     * 将数据库数值映射为 [DownloadStatus]。
     */
    private fun Long.toDownloadStatus(): DownloadStatus = when (this) {
        0L -> DownloadStatus.Pending
        1L -> DownloadStatus.Downloading
        2L -> DownloadStatus.Success
        3L -> DownloadStatus.Failed
        else -> DownloadStatus.Failed
    }
}
