package com.perol.pixez.shared.ui.navigation.animation.system

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.lifecycle.Lifecycle
import com.itgsa.animation.sharedview.ViewAnimationConfig
import com.itgsa.animation.sharedview.ViewAnimationExtras
import com.itgsa.animation.sharedview.ViewAnimationListener
import com.itgsa.animation.sharedview.ViewAnimationManager
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.animation.TransitionTarget
import com.perol.pixez.shared.ui.navigation.animation.TransitionTargetKind
import com.perol.pixez.shared.ui.navigation.toTransitionTarget
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.UUID
import java.util.WeakHashMap
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * 系统级原生窗口卡片转场调度：
 * 标准 ITGSA 协议优先，再尝试 OPPO 旧无缝、vivo OneShot、小米圆角协议；
 * 设备不支持、处于分屏/小窗或捕获失败时返回 false，由调用方自动回退现有 CardExpandLayer。
 */
object SystemIllustCardTransition {
    private const val TAG = "SystemIllustCardTransition"
    private const val MAX_SESSIONS = 16
    const val EXTRA_SESSION = "pixez_system_card_transition_session"

    private class Session(
        val originTarget: TransitionTarget,
        var displayedTarget: TransitionTarget,
        val sourceActivity: WeakReference<ComponentActivity>,
        val sourceWindow: SystemCardWindowGeometry,
        val thumbnail: Bitmap,
        val canRefreshBitmap: Boolean,
        val canConfigureBlur: Boolean,
        val canConfigureBackgroundScale: Boolean,
        val method: SystemCardTransitionMethod,
        val oplusSdkWindow: Boolean,
        val backAnimMetadata: String?,
        val openingBounds: Rect,
        val windowCoordinates: Boolean,
        val allowPartialSource: Boolean,
        val openingRadius: Float,
        val sourceAnchor: SystemIllustCardAnchor,
    ) {
        var oplusOpening: OplusCardTransition.Opening? = null
        var vivoOpening: VivoCardTransition.Opening? = null
        val motionTracker = SystemWindowMotionPhaseTracker()
    }

    private val sessions = LinkedHashMap<String, Session>()
    private val openingJobs = WeakHashMap<ComponentActivity, Job>()
    private var latestWindowRequestToken: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _lastOpenedMethod = MutableStateFlow<SystemCardTransitionMethod?>(null)
    val lastOpenedMethod: StateFlow<SystemCardTransitionMethod?> = _lastOpenedMethod.asStateFlow()

    /** 兼容 sharedview-kit 1.0.0.5 / 1.0.0.6：存在 prepareViewAnimationIntent 时自动调用，消除系统自动转场冲突。 */
    private val prepareOfficialIntentMethod: Method? by lazy {
        runCatching {
            ViewAnimationManager::class.java.getMethod("prepareViewAnimationIntent", Intent::class.java)
        }.getOrNull()
    }

    private fun dispatchMotionByToken(token: String, phase: SystemWindowMotionPhase) {
        val deliver = Runnable {
            val session = sessions[token] ?: return@Runnable
            session.motionTracker.accept(phase)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            deliver.run()
        } else {
            mainHandler.post(deliver)
        }
    }

    private fun windowGeometry(activity: Activity): SystemCardWindowGeometry {
        val display = activity.display
        val windowBounds = activity.windowManager.currentWindowMetrics.bounds
        return SystemCardWindowGeometry(
            left = windowBounds.left,
            top = windowBounds.top,
            right = windowBounds.right,
            bottom = windowBounds.bottom,
            displayId = display?.displayId ?: 0,
            rotation = display?.rotation ?: 0,
            densityDpi = activity.resources.configuration.densityDpi,
        )
    }

    internal fun deviceCapability(
        activity: Activity?,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): SystemCardCapability {
        if (preference == SystemCardTransitionPreference.OFF) {
            return SystemCardCapability()
        }
        val automatic = preference == SystemCardTransitionPreference.AUTO
        val checksOfficial = automatic || preference == SystemCardTransitionPreference.OFFICIAL
        val checksOplus = automatic || preference == SystemCardTransitionPreference.OPLUS_LEGACY
        val oplusSystemManager = (checksOfficial || checksOplus) && OplusCardTransition.hasSystemManager
        val conditions = if (oplusSystemManager) OplusCardTransition.conditions(activity) else null
        val summary = conditions?.toString()
        val oplusBlocked = conditions?.blocked == true

        val officialSupport = if (checksOfficial && !oplusBlocked) {
            runCatching { ViewAnimationManager.isViewAnimationSupported() }.getOrNull()
        } else {
            null
        }
        val officialAvailable = officialSupport != null && officialSupport > 0
        val oplusAvailable = checksOplus && !oplusBlocked && OplusCardTransition.available
        val vivoAvailable = (automatic || preference == SystemCardTransitionPreference.VIVO_ONESHOT) &&
            VivoCardTransition.available
        val xiaomiAvailable = (automatic || preference == SystemCardTransitionPreference.XIAOMI_ROUNDED) &&
            RoundedCardTransition.available

        val method = resolvePreferredSystemMethod(
            preference = preference,
            officialAvailable = officialAvailable,
            oplusAvailable = oplusAvailable,
            vivoAvailable = vivoAvailable,
            xiaomiAvailable = xiaomiAvailable,
            oplusBlocked = oplusBlocked,
        )
        val capability = SystemCardCapability(
            method = method,
            systemConditionSummary = summary,
            officialSupport = officialSupport,
        )
        return when (method) {
            SystemCardTransitionMethod.OFFICIAL -> {
                val extras = runCatching { ViewAnimationManager.getViewAnimationExtras() }.getOrNull()
                capability.copy(
                    configurableBlur = extras?.containsKey(ViewAnimationExtras.EXTRA_BLUR) == true,
                    backAnimMetadata = extras?.get(ViewAnimationExtras.EXTRA_BACK_ANIM_TYPE),
                    oplusSdkWindow = oplusSystemManager,
                    canConfigureBackgroundScale = extras?.containsKey(ViewAnimationExtras.EXTRA_BACKGROUND_SCALE) == true,
                    canConfigureColor = extras?.containsKey(ViewAnimationExtras.EXTRA_COLOR) == true,
                    canRefreshBitmap = extras?.containsKey(ViewAnimationExtras.EXTRA_BITMAP) == true,
                    officialBoundsWindowCoordinates = officialBoundsUseWindowCoordinates(
                        extras?.get(ViewAnimationExtras.EXTRA_BOUNDS),
                    ),
                )
            }
            SystemCardTransitionMethod.VIVO_ONESHOT -> capability.copy(
                configurableBlur = VivoCardTransition.configurableBlur,
            )
            else -> capability
        }
    }

    /** 探测当前设备在该偏好下实际会命中的系统协议类型（供设置页状态展示）。 */
    fun probeMethod(
        activity: Activity?,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): SystemCardTransitionMethod {
        if (activity == null || activity.isInMultiWindowMode) return SystemCardTransitionMethod.NONE
        return deviceCapability(activity, preference).method
    }

    fun isDeviceSupported(
        activity: Activity?,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): Boolean {
        if (activity == null || activity.isInMultiWindowMode) return false
        return deviceCapability(activity, preference).available
    }

    fun canAttempt(
        activity: ComponentActivity,
        config: Config,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): Boolean {
        val target = config.toTransitionTarget() ?: return false
        return canAttempt(activity, target, preference)
    }

    fun canAttempt(
        activity: ComponentActivity,
        target: TransitionTarget,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): Boolean {
        if (preference == SystemCardTransitionPreference.OFF) return false
        val isMultiWindow = activity.isInMultiWindowMode
        val anchor = if (!isMultiWindow) SystemIllustCardAnchorRegistry.peekAnchor(activity, target) else null
        val capability = if (anchor != null) deviceCapability(activity, preference) else null
        return shouldAttemptSystemCardTransition(
            isMultiWindowOrFloating = isMultiWindow,
            hasSourceAnchor = anchor != null,
            capabilityAvailable = capability?.available == true,
        )
    }

    fun updateDisplayedIllust(
        token: String?,
        displayedIllustId: Long,
        originIllustId: Long? = null,
    ) {
        if (token == null) return
        val session = sessions[token] ?: return
        if (session.originTarget.kind != TransitionTargetKind.Illust) return
        if (originIllustId != null && session.originTarget.id != originIllustId) return
        session.displayedTarget = TransitionTarget(TransitionTargetKind.Illust, displayedIllustId)
    }

    /** false 表示未启动系统窗口，调用方回退原有 CardExpandLayer 导航。 */
    suspend fun tryOpen(
        activity: ComponentActivity,
        config: Config,
        buildIntent: (sessionToken: String) -> Intent,
        isCurrent: () -> Boolean,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): Boolean {
        val target = config.toTransitionTarget() ?: return false
        return tryOpen(activity, target, buildIntent, isCurrent, preference)
    }

    /** false 表示未启动系统窗口，调用方回退原有 CardExpandLayer 导航。 */
    suspend fun tryOpen(
        activity: ComponentActivity,
        target: TransitionTarget,
        buildIntent: (sessionToken: String) -> Intent,
        isCurrent: () -> Boolean,
        preference: SystemCardTransitionPreference = SystemCardTransitionPreference.AUTO,
    ): Boolean {
        val job = currentCoroutineContext()[Job]
        if (job != null) {
            val previous = openingJobs.put(activity, job)
            if (previous !== job) previous?.cancel()
        }
        try {
            fun rejected(reason: String): Boolean {
                Napier.i(tag = TAG) { "未请求系统展开 target=$target reason=$reason" }
                return false
            }
            if (preference == SystemCardTransitionPreference.OFF) return rejected("preference_off")
            if (activity.isInMultiWindowMode) return rejected("multi_window_mode")
            val anchor = SystemIllustCardAnchorRegistry.takeAnchor(activity, target)
                ?: return rejected("source_anchor_missing")
            if (!anchor.belongsToWindow(activity.window.decorView)) return rejected("source_window_mismatch")
            val sourceWindow = windowGeometry(activity)
            val capability = deviceCapability(activity, preference)
            if (!capability.available) {
                return rejected("system_protocol_unavailable ${capability.systemConditionSummary.orEmpty()}")
            }
            val hasLayer = anchor.captureLayer() != null
            val capturedImage = if (hasLayer) anchor.captureBitmap() else null
            currentCoroutineContext().ensureActive()
            if (!isCurrent()) return rejected("request_expired_before_capture")
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                !activity.window.decorView.hasWindowFocus()
            ) {
                return rejected("source_window_inactive")
            }

            val windowCoordinates = capability.method == SystemCardTransitionMethod.VIVO_ONESHOT ||
                capability.officialBoundsWindowCoordinates
            val bounds = anchor.bounds(windowCoordinates, allowPartial = capturedImage != null)
                ?: return rejected("source_bounds_unavailable")

            val sourceBackgroundColor = anchor.backgroundColorArgb
            val thumbnail = if (capturedImage != null) {
                val pixels = capturedImage.asAndroidBitmap()
                withContext(Dispatchers.Default) {
                    compositeOverBackgroundColor(pixels, sourceBackgroundColor)
                } ?: return rejected("source_pixels_unavailable")
            } else {
                val captureBounds = anchor.bounds(windowCoordinates = true)
                    ?: return rejected("source_bounds_unavailable")
                captureWindowRegion(activity, captureBounds) ?: return rejected("source_pixels_unavailable")
            }
            currentCoroutineContext().ensureActive()
            if (!isCurrent()) return rejected("request_expired_after_pixels")
            if (abs(thumbnail.width - bounds.width()) > 1 ||
                abs(thumbnail.height - bounds.height()) > 1
            ) {
                return rejected("source_size_mismatch bitmap=${thumbnail.width}x${thumbnail.height} bounds=$bounds")
            }
            val radius = anchor.radiusPx() ?: return rejected("source_radius_unavailable")
            val canConfigureBlur = capability.configurableBlur
            val canConfigureBackgroundScale = capability.canConfigureBackgroundScale
            val configuration = Bundle().apply {
                if (canConfigureBlur) putBoolean(ViewAnimationExtras.EXTRA_BLUR, true)
                if (canConfigureBackgroundScale) putFloat(ViewAnimationExtras.EXTRA_BACKGROUND_SCALE, 1f)
                if (capability.oplusSdkWindow && capability.canConfigureColor) {
                    putInt(ViewAnimationExtras.EXTRA_COLOR, sourceBackgroundColor)
                }
            }
            val prefix = when (capability.method) {
                SystemCardTransitionMethod.VIVO_ONESHOT -> "vivo"
                SystemCardTransitionMethod.OPLUS_LEGACY -> "oplus"
                SystemCardTransitionMethod.XIAOMI_ROUNDED -> "rounded"
                SystemCardTransitionMethod.OFFICIAL -> "sdk"
                SystemCardTransitionMethod.NONE -> return rejected("no_protocol")
            }
            val token = "$prefix:${UUID.randomUUID()}"
            val requestedAtMs = SystemClock.uptimeMillis()
            val session = Session(
                originTarget = target,
                displayedTarget = target,
                sourceActivity = WeakReference(activity),
                sourceWindow = sourceWindow,
                thumbnail = thumbnail,
                canRefreshBitmap = capability.canRefreshBitmap,
                canConfigureBlur = canConfigureBlur,
                canConfigureBackgroundScale = canConfigureBackgroundScale,
                method = capability.method,
                oplusSdkWindow = capability.oplusSdkWindow,
                backAnimMetadata = capability.backAnimMetadata,
                openingBounds = Rect(bounds),
                windowCoordinates = windowCoordinates,
                allowPartialSource = capturedImage != null,
                openingRadius = radius,
                sourceAnchor = anchor,
            )
            // 仅捕获轻量 token 与时间戳，绝不捕获 session/thumbnail，防止系统 Binder stub 泄漏位图。
            val listener = object : ViewAnimationListener {
                private fun record(event: String, animMode: Int) {
                    val returning = animMode == ViewAnimationManager.ANIM_MODE_BACK
                    if (returning || animMode == ViewAnimationManager.ANIM_MODE_OPEN) {
                        val phase = when (event) {
                            "start" -> if (returning) SystemWindowMotionPhase.RETURNING else SystemWindowMotionPhase.OPENING
                            "cancel" -> if (returning) SystemWindowMotionPhase.RETURN_CANCELLED else SystemWindowMotionPhase.OPEN_CANCELLED
                            else -> if (returning) SystemWindowMotionPhase.RETURNED else SystemWindowMotionPhase.OPENED
                        }
                        dispatchMotionByToken(token, phase)
                    }
                    val mode = when (animMode) {
                        ViewAnimationManager.ANIM_MODE_OPEN -> "OPEN"
                        ViewAnimationManager.ANIM_MODE_BACK -> "BACK"
                        else -> animMode.toString()
                    }
                    Napier.d(tag = TAG) {
                        "session=$token mode=$mode event=$event elapsedMs=${SystemClock.uptimeMillis() - requestedAtMs}"
                    }
                }
                override fun onAnimationStart(animMode: Int) = record("start", animMode)
                override fun onAnimationCancel(animMode: Int) = record("cancel", animMode)
                override fun onAnimationEnd(animMode: Int) = record("end", animMode)
            }
            val optionsBundle = when (capability.method) {
                SystemCardTransitionMethod.VIVO_ONESHOT ->
                    VivoCardTransition.open(thumbnail, bounds, radius, blurEnabled = true, listener)
                        ?.also { session.vivoOpening = it }?.options
                SystemCardTransitionMethod.OPLUS_LEGACY ->
                    OplusCardTransition.open(activity, thumbnail, bounds, radius, sourceBackgroundColor, listener)
                        ?.also { session.oplusOpening = it }?.options
                SystemCardTransitionMethod.XIAOMI_ROUNDED ->
                    RoundedCardTransition.options(activity, thumbnail, bounds, radius, sourceBackgroundColor) { event ->
                        when (event) {
                            "open_start" -> listener.onAnimationStart(ViewAnimationManager.ANIM_MODE_OPEN)
                            "open_end" -> listener.onAnimationEnd(ViewAnimationManager.ANIM_MODE_OPEN)
                            "return_start" -> listener.onAnimationStart(ViewAnimationManager.ANIM_MODE_BACK)
                            "return_end" -> listener.onAnimationEnd(ViewAnimationManager.ANIM_MODE_BACK)
                        }
                    }?.toBundle()
                SystemCardTransitionMethod.OFFICIAL ->
                    runCatching {
                        ViewAnimationManager.makeViewAnimationOptions(thumbnail, bounds, radius, configuration, listener)
                            ?.toBundle()
                    }.getOrNull()
                SystemCardTransitionMethod.NONE -> null
            } ?: return rejected("system_options_null protocol=${capability.method}")

            latestWindowRequestToken = token
            while (sessions.size >= MAX_SESSIONS) {
                val oldestKey = sessions.entries.firstOrNull()?.key ?: break
                val evicted = sessions.remove(oldestKey) ?: break
                evictSession(oldestKey, evicted)
            }
            sessions[token] = session
            var launched = false
            try {
                currentCoroutineContext().ensureActive()
                val canLaunch = isCurrent() &&
                    activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    !activity.isInMultiWindowMode &&
                    activity.window.decorView.hasWindowFocus() &&
                    windowGeometry(activity) == sourceWindow &&
                    anchor.matchesWindowGeometry(
                        activity.window.decorView,
                        bounds,
                        radius,
                        windowCoordinates,
                        allowPartial = capturedImage != null,
                    )
                if (!canLaunch) return rejected("request_expired_before_launch")

                val rawIntent = buildIntent(token).putExtra(EXTRA_SESSION, token)
                val launchIntent = if (capability.method == SystemCardTransitionMethod.OFFICIAL) {
                    runCatching {
                        prepareOfficialIntentMethod?.invoke(null, rawIntent) as? Intent
                    }.getOrNull() ?: rawIntent
                } else {
                    rawIntent
                }
                activity.startActivity(launchIntent, optionsBundle)
                launched = true
                _lastOpenedMethod.value = session.method
                Napier.i(tag = TAG) { "session=$token 系统卡片转场已请求 target=$target protocol=${capability.method}" }
                return true
            } catch (error: RuntimeException) {
                Napier.w(tag = TAG, throwable = error) { "系统拒绝窗口转场，回退应用内转场" }
                return false
            } finally {
                if (!launched) {
                    sessions.remove(token)
                    session.vivoOpening?.abandon()
                    if (latestWindowRequestToken == token) {
                        when (session.method) {
                            SystemCardTransitionMethod.OPLUS_LEGACY -> OplusCardTransition.cancel()
                            SystemCardTransitionMethod.OFFICIAL -> runCatching {
                                ViewAnimationManager.cancelCurrentViewAnimation()
                            }
                            else -> Unit
                        }
                        latestWindowRequestToken = null
                    }
                }
            }
        } finally {
            if (job != null && openingJobs[activity] === job) {
                openingJobs.remove(activity)
            }
        }
    }

    /**
     * 淘汰最旧会话：按该会话实际命中的系统协议结束其未完成的窗口动画，
     * 并在确认位图已无在途引用后释放，避免会话数触顶时大位图长期滞留。
     */
    private fun evictSession(token: String, session: Session) {
        session.vivoOpening?.abandon()
        if (hasUnfinishedWindowAnimation(session)) {
            when (session.method) {
                SystemCardTransitionMethod.OPLUS_LEGACY -> OplusCardTransition.cancel()
                SystemCardTransitionMethod.OFFICIAL -> runCatching {
                    ViewAnimationManager.cancelCurrentViewAnimation()
                }
                else -> Unit
            }
        }
        if (hasInFlightThumbnailReference(token, session)) return
        runCatching {
            if (!session.thumbnail.isRecycled) session.thumbnail.recycle()
        }.onFailure { error ->
            Napier.w(tag = TAG, throwable = error) { "淘汰会话位图释放失败 session=$token" }
        }
    }

    /** 该会话是否仍可能有未完成的系统窗口动画；协议取消接口是全局语义，只在确有在途动画时调用。 */
    private fun hasUnfinishedWindowAnimation(session: Session): Boolean =
        when (session.motionTracker.currentPhase) {
            SystemWindowMotionPhase.RETURNED,
            SystemWindowMotionPhase.RETURN_CANCELLED -> false
            else -> true
        }

    /**
     * 位图是否仍可能被系统窗口转场持有：最新一次窗口请求尚未收尾、
     * 其他会话共享同一张位图，或该会话窗口动画尚未进入终态（系统侧仍可能读取该位图）。
     */
    private fun hasInFlightThumbnailReference(token: String, session: Session): Boolean =
        latestWindowRequestToken == token ||
            sessions.values.any { it.thumbnail === session.thumbnail } ||
            hasUnfinishedWindowAnimation(session)

    /** 预测返回手势中途取消时复位待退出状态，避免残留到后续非返回退出路径。 */
    fun cancelReturn(activity: Activity) {
        val token = activity.intent?.getStringExtra(EXTRA_SESSION) ?: return
        val session = sessions[token] ?: return
        session.motionTracker.returnMotionEnabled = false
    }

    fun refreshReturn(
        activity: Activity,
        reason: String,
        preparingToFinish: Boolean = false,
    ) {
        val token = activity.intent?.getStringExtra(EXTRA_SESSION) ?: return
        if (!preparingToFinish) return
        val session = sessions[token]
        val source = session?.sourceActivity?.get()
        val childWindow = windowGeometry(activity)
        val sameWindow = session != null &&
            source != null &&
            !source.isFinishing &&
            !source.isDestroyed &&
            !source.isInMultiWindowMode &&
            !activity.isInMultiWindowMode &&
            windowGeometry(source) == session.sourceWindow &&
            childWindow.displayId == session.sourceWindow.displayId &&
            childWindow.rotation == session.sourceWindow.rotation

        val resolvedBounds = if (sameWindow) {
            session.sourceAnchor.resolveReturnBounds(
                decor = source.window.decorView,
                openingBounds = session.openingBounds,
                expectedRadiusPx = session.openingRadius,
                windowCoordinates = session.windowCoordinates,
                allowPartial = session.allowPartialSource,
            )
        } else {
            null
        }
        val sourceAvailable = session != null && shouldUseSourceReturnLanding(
            originIllustId = if (session.originTarget.kind == session.displayedTarget.kind) session.originTarget.id else -1L,
            displayedIllustId = session.displayedTarget.id,
            sameWindow = sameWindow,
            anchorMatchesGeometry = resolvedBounds != null,
        )
        session?.motionTracker?.returnMotionEnabled = sourceAvailable
        val bounds = if (sourceAvailable) resolvedBounds else null
        if (!sourceAvailable) {
            Napier.i(tag = TAG) {
                "返回落点失效，改用系统非锚点退场: reason=$reason origin=${session?.originTarget} displayed=${session?.displayedTarget} sameWindow=$sameWindow"
            }
        }
        if (token.startsWith("vivo:")) {
            session?.vivoOpening?.prepareReturn(
                bitmap = session.thumbnail,
                bounds = bounds,
                radius = session.openingRadius,
                enabled = sourceAvailable,
                blurEnabled = true,
            )
            return
        }
        if (token.startsWith("oplus:")) {
            OplusCardTransition.prepareReturn(
                target = activity,
                opening = session?.oplusOpening,
                initialBounds = session?.openingBounds,
                bounds = bounds,
                enabled = sourceAvailable,
            )
            return
        }
        if (token.startsWith("rounded:")) {
            source?.let {
                RoundedCardTransition.refreshReturn(it, bounds, sourceAvailable)
            }
            return
        }
        if (!token.startsWith("sdk:") || session == null) return
        val currentRadius = session.openingRadius.takeIf { sourceAvailable }
        val oplusSdkWindow = session.oplusSdkWindow
        val plan = resolveOfficialCardReturnPlan(
            metadata = session.backAnimMetadata,
            oplusSdkWindow = oplusSdkWindow,
            preparingToFinish = preparingToFinish,
            motionEnabled = true,
            sourceAvailable = sourceAvailable,
        ) ?: return
        val config = ViewAnimationConfig()
        plan.backAnimType?.let { config.setBackAnimType(it) }
        if (plan.useSourceBounds && bounds != null) config.setBounds(bounds)
        if (plan.updateRadius && currentRadius != null) config.setRadius(currentRadius)
        val bundle = config.toBundle()
        if (bounds != null && session.canRefreshBitmap &&
            (!oplusSdkWindow || plan.useSourceBounds)
        ) {
            bundle.putParcelable(ViewAnimationExtras.EXTRA_BITMAP, session.thumbnail)
        }
        if (plan.updateEffects && session.canConfigureBlur) {
            bundle.putBoolean(ViewAnimationExtras.EXTRA_BLUR, true)
        }
        if (plan.updateEffects && session.canConfigureBackgroundScale) {
            bundle.putFloat(ViewAnimationExtras.EXTRA_BACKGROUND_SCALE, 1f)
        }
        runCatching {
            ViewAnimationManager.overrideViewAnimationTransition(activity, bundle)
        }.onFailure {
            Napier.w(tag = TAG, throwable = it) { "更新标准返回转场失败" }
        }
    }

    fun afterFinish(activity: Activity) {
        val token = activity.intent?.getStringExtra(EXTRA_SESSION) ?: return
        sessions[token]?.vivoOpening?.afterFinish(activity)
    }

    fun release(token: String?) {
        if (token != null) {
            sessions.remove(token)?.vivoOpening?.abandon()
        }
        if (latestWindowRequestToken == token) latestWindowRequestToken = null
    }

    private fun compositeOverBackgroundColor(source: Bitmap, backgroundColor: Int): Bitmap? {
        val softwareSource = try {
            if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            } else {
                source
            }
        } catch (error: IllegalArgumentException) {
            Napier.w(tag = TAG, throwable = error) { "卡片位图软件化失败" }
            return null
        }
        var backed: Bitmap? = null
        try {
            backed = Bitmap.createBitmap(softwareSource.width, softwareSource.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(backed)
            canvas.drawColor(backgroundColor)
            canvas.drawBitmap(softwareSource, 0f, 0f, null)
            return toSharedImmutableBitmap(backed)
        } finally {
            if (backed != null && !backed.isRecycled) backed.recycle()
            if (softwareSource !== source) softwareSource.recycle()
        }
    }

    private suspend fun captureWindowRegion(activity: ComponentActivity, windowBounds: Rect): Bitmap? =
        suspendCancellableCoroutine { continuation ->
            val bitmap = Bitmap.createBitmap(windowBounds.width(), windowBounds.height(), Bitmap.Config.ARGB_8888)
            continuation.invokeOnCancellation {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            try {
                PixelCopy.request(
                    activity.window,
                    windowBounds,
                    bitmap,
                    { result ->
                        if (!continuation.isActive || result != PixelCopy.SUCCESS) {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            if (continuation.isActive) continuation.resume(null)
                            return@request
                        }
                        val shared = toSharedImmutableBitmap(bitmap)
                        if (shared !== bitmap && !bitmap.isRecycled) bitmap.recycle()
                        continuation.resume(shared)
                    },
                    Handler(Looper.getMainLooper()),
                )
            } catch (error: IllegalArgumentException) {
                Napier.w(tag = TAG, throwable = error) { "卡片矩形像素复制失败" }
                if (!bitmap.isRecycled) bitmap.recycle()
                if (continuation.isActive) continuation.resume(null)
            }
        }

    /** 转换为 Ashmem 共享不可变位图（API 31+），跨 Binder 传参走 FD 而非内联拷贝像素，规避 1MB 超限崩溃。 */
    private fun toSharedImmutableBitmap(source: Bitmap): Bitmap {
        val shared = runCatching { source.asShared() }.getOrNull() ?: return source
        if (shared !== source && !source.isRecycled) {
            source.recycle()
        }
        return shared
    }
}
