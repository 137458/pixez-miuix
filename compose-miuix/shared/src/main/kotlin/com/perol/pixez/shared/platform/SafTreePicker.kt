package com.perol.pixez.shared.platform

import android.app.Activity
import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * 持久化目录读写授权并返回 tree URI 文本。
 *
 * 授权失败（极少数 ROM 拒绝持久化）时本次选择仍然可用，仅重启后需重新授权，故只记录警告不抛出。
 */
internal fun persistTreeUri(resolver: ContentResolver, uri: Uri): String {
    runCatching {
        resolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }.onFailure { Napier.w("持久化 SAF 目录授权失败 uri=$uri", it, tag = "SafTreePicker") }
    return uri.toString()
}

/**
 * 当前处于 resumed 态的 [ComponentActivity] 跟踪器。
 *
 * 保存动作发生在后台协程里，拿不到 CompositionLocal；应用内全部 Activity 都是 ComponentActivity，
 * 因此这里用 ActivityLifecycleCallbacks 记录当前 Activity，再借它的 ActivityResultRegistry
 * 拉起目录选择并接收结果——无需新增清单声明，也无需改动任何 Activity。
 */
internal object CurrentActivityTracker {
    @Volatile
    private var resumedActivity: ComponentActivity? = null

    @Volatile
    private var registered = false

    /** 当前 resumed 的 Activity；应用在后台或尚未注册时返回 null。 */
    fun currentResumed(): ComponentActivity? {
        ensureRegistered()
        return resumedActivity
    }

    @Synchronized
    private fun ensureRegistered() {
        if (registered) return
        val application = BrowserLauncherContext.applicationContext?.applicationContext as? Application ?: return
        application.registerActivityLifecycleCallbacks(callbacks)
        registered = true
    }

    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityResumed(activity: Activity) {
            if (activity is ComponentActivity) resumedActivity = activity
        }

        override fun onActivityPaused(activity: Activity) {
            if (resumedActivity === activity) resumedActivity = null
        }

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) {
            if (resumedActivity === activity) resumedActivity = null
        }
    }
}

/**
 * 保存期目录选择器：未授权时由保存流程调用，拉起 ACTION_OPEN_DOCUMENT_TREE 并挂起等待结果。
 *
 * - 应用不在前台（无 resumed Activity）、拉起失败、用户取消或超时一律返回 null，调用方按保存失败处理；
 * - 注册到当前 Activity 的 ActivityResultRegistry（无生命周期重载），结果由 ComponentActivity 自行派发。
 */
object AndroidSafTreePicker : SafTreePicker {

    /** 等待用户选择的上限：超时后本次保存失败，避免协程无限挂起。 */
    private const val PICK_TIMEOUT_MS = 10 * 60 * 1000L

    override suspend fun pickTreeUri(): String? {
        val deferred = CompletableDeferred<String?>()
        var launcher: ActivityResultLauncher<Uri?>? = null
        return try {
            val activity = withContext(Dispatchers.Main.immediate) { CurrentActivityTracker.currentResumed() }
                ?: return null
            withContext(Dispatchers.Main.immediate) {
                val key = "pixez_saf_tree_" + UUID.randomUUID().toString()
                val created = activity.activityResultRegistry.register(
                    key,
                    ActivityResultContracts.OpenDocumentTree(),
                ) { uri: Uri? ->
                    deferred.complete(uri?.let { persistTreeUri(activity.contentResolver, it) })
                }
                launcher = created
                created.launch(null)
            }
            withTimeoutOrNull(PICK_TIMEOUT_MS) { deferred.await() }
                .also { deferred.complete(null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Napier.w("拉起 SAF 目录选择失败", e, tag = "SafTreePicker")
            null
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                runCatching { launcher?.unregister() }
            }
        }
    }
}

/**
 * 设置页用的目录选择器：拉起 ACTION_OPEN_DOCUMENT_TREE，持久化授权后把 tree URI 文本回传。
 *
 * @param onResult 选中回调；取消时参数为 null。
 * @return 触发选择器的无参函数。
 */
@Composable
fun rememberSafTreePicker(onResult: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        onResult(uri?.let { persistTreeUri(context.contentResolver, it) })
    }
    return { launcher.launch(null) }
}
