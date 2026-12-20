package com.perol.pixez.shared.ui.navigation.animation.system

import android.app.Activity
import android.app.ActivityOptions
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.itgsa.animation.sharedview.ViewAnimationListener
import com.itgsa.animation.sharedview.ViewAnimationManager
import io.github.aakira.napier.Napier
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/** vivo OneShot 窗口协议；打开和返回使用窗口坐标，回调仅记录系统实际通知。 */
internal object VivoCardTransition {
    private const val TAG = "VivoCardTransition"

    private data class Protocol(
        val open: Method,
        val overrideOptions: Method,
        val started: Class<*>,
        val finished: Class<*>,
        val blur: Method?,
    )

    private val protocol: Protocol? by lazy {
        try {
            val started = Class.forName("android.app.ActivityOptions\$OnAnimationStartedListener", false, null)
            val finished = Class.forName("android.app.ActivityOptions\$OnAnimationFinishedListener", false, null)
            require(started.isInterface && finished.isInterface)
            started.getMethod("onAnimationStarted", Long::class.javaPrimitiveType)
            finished.getMethod("onAnimationFinished", Long::class.javaPrimitiveType)
            Protocol(
                ActivityOptions::class.java.getMethod(
                    "makeOneShotThumbnailAnimation",
                    Bitmap::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    Handler::class.java,
                    started,
                    finished,
                ),
                Activity::class.java.getMethod("overrideTransitionOptions", Bundle::class.java),
                started,
                finished,
                optional(ActivityOptions::class.java, "setOneShotEnableBlur", Boolean::class.javaPrimitiveType!!),
            )
        } catch (_: ClassNotFoundException) {
            null
        } catch (_: NoSuchMethodException) {
            null
        } catch (error: IllegalArgumentException) {
            Napier.w(tag = TAG, throwable = error) { "OneShot 回调契约不匹配" }
            null
        } catch (error: SecurityException) {
            Napier.w(tag = TAG, throwable = error) { "系统不允许访问 OneShot 窗口协议" }
            null
        } catch (error: LinkageError) {
            Napier.w(tag = TAG, throwable = error) { "OneShot 窗口协议依赖不可用" }
            null
        }
    }

    val available: Boolean get() = protocol != null
    val configurableBlur: Boolean get() = protocol?.blur != null
    private val mainHandler = Handler(Looper.getMainLooper())

    internal class CallbackPhase(val open: Boolean) {
        var started = false
        var finished = false
    }

    internal class Opening internal constructor(
        private val listener: ViewAnimationListener,
    ) {
        lateinit var options: Bundle
            internal set
        private var pendingReturn: Bundle? = null
        private var suppressReturn = false
        private var abandoned = false
        private var returnPhase: CallbackPhase? = null

        internal fun beginPhase(open: Boolean): CallbackPhase = CallbackPhase(open).also {
            if (!open) {
                returnPhase = it
            }
        }

        internal fun record(phase: CallbackPhase, started: Boolean) {
            if (abandoned || phase.finished || (!phase.open && returnPhase !== phase)) return
            if (started && phase.started) return
            if (started) phase.started = true else phase.finished = true
            val mode = if (phase.open) ViewAnimationManager.ANIM_MODE_OPEN else ViewAnimationManager.ANIM_MODE_BACK
            if (started) listener.onAnimationStart(mode) else listener.onAnimationEnd(mode)
        }

        fun prepareReturn(
            bitmap: Bitmap,
            bounds: Rect?,
            radius: Float,
            enabled: Boolean,
            blurEnabled: Boolean,
        ): Boolean {
            returnPhase = null
            suppressReturn = !enabled
            pendingReturn = if (enabled && bounds != null) {
                makeOptions(this, bitmap, bounds, radius, open = false, blurEnabled = blurEnabled)?.toBundle()
            } else Bundle()
            if (pendingReturn == null) {
                pendingReturn = Bundle()
                Napier.w(tag = TAG) { "OneShot 返回参数不可用，交还普通窗口返回" }
                return false
            }
            return enabled && bounds != null
        }

        /** finish 已提交后才覆盖正在收集的返回转场。 */
        fun afterFinish(target: Activity): Boolean {
            if (!target.isFinishing) return false
            val bundle = pendingReturn ?: return false
            pendingReturn = null
            try {
                protocol!!.overrideOptions.invoke(target, bundle)
                if (suppressReturn) {
                    @Suppress("DEPRECATION")
                    target.overridePendingTransition(0, 0)
                }
                return !suppressReturn
            } catch (error: ReflectiveOperationException) {
                Napier.w(tag = TAG, throwable = cause(error)) { "OneShot 返回提交失败" }
            } catch (error: SecurityException) {
                Napier.w(tag = TAG, throwable = error) { "系统拒绝 OneShot 返回提交" }
            }
            return false
        }

        fun abandon() {
            abandoned = true
            pendingReturn = null
        }
    }

    fun open(
        bitmap: Bitmap,
        bounds: Rect,
        radius: Float,
        blurEnabled: Boolean,
        listener: ViewAnimationListener,
    ): Opening? {
        if (protocol == null) return null
        val opening = Opening(listener)
        val options = makeOptions(opening, bitmap, bounds, radius, open = true, blurEnabled = blurEnabled)
            ?: return null
        opening.options = options.toBundle()
        return opening
    }

    private fun makeOptions(
        opening: Opening,
        bitmap: Bitmap,
        bounds: Rect,
        radius: Float,
        open: Boolean,
        blurEnabled: Boolean,
    ): ActivityOptions? {
        val api = protocol ?: return null
        return try {
            val phase = opening.beginPhase(open)
            val started = callback(api.started, "onAnimationStarted") { opening.record(phase, started = true) }
            val finished = callback(api.finished, "onAnimationFinished") { opening.record(phase, started = false) }
            val options = api.open.invoke(
                null,
                bitmap,
                bounds.left,
                bounds.top,
                radius,
                open,
                mainHandler,
                started,
                finished,
            ) as? ActivityOptions ?: return null
            runCatching { api.blur?.invoke(options, blurEnabled) }
            options
        } catch (error: ReflectiveOperationException) {
            Napier.w(tag = TAG, throwable = cause(error)) { "OneShot 参数构造失败" }
            null
        } catch (error: SecurityException) {
            Napier.w(tag = TAG, throwable = error) { "系统拒绝 OneShot 参数访问" }
            null
        } catch (error: IllegalArgumentException) {
            Napier.w(tag = TAG, throwable = error) { "OneShot 回调参数不匹配" }
            null
        } catch (error: LinkageError) {
            Napier.w(tag = TAG, throwable = error) { "OneShot 协议依赖不可用" }
            null
        }
    }

    private fun callback(type: Class<*>, event: String, action: () -> Unit): Any =
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                event -> {
                    mainHandler.post { action() }
                    null
                }
                "equals" -> proxy === args?.get(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "OneShotCallback($event)"
                else -> null
            }
        }

    private fun optional(type: Class<*>, name: String, vararg parameters: Class<*>): Method? = try {
        type.getMethod(name, *parameters)
    } catch (_: NoSuchMethodException) {
        null
    } catch (error: SecurityException) {
        Napier.w(tag = TAG, throwable = error) { "系统不允许访问可选 OneShot 方法 $name" }
        null
    }

    private fun cause(error: ReflectiveOperationException): Throwable =
        (error as? InvocationTargetException)?.targetException ?: error
}
