package com.perol.pixez.shared.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 页面内浮层（如全屏看图器）对系统/手势返回的临时接管。
 *
 * 根导航在出栈前先询问本拦截器：返回 true 表示浮层已消费本次返回，
 * 根导航不得再 pop 页面；否则按原逻辑出栈。
 * 同时根层的预测性返回与左缘拖拽在手势起始阶段即被禁用，避免详情页先被拖出再关闭浮层。
 */
class BackInterceptorHolder {

    private var handler: (() -> Boolean)? by mutableStateOf(null)

    /** 当前是否有浮层接管返回。读取该值会让调用方随注册状态重组。 */
    val isActive: Boolean get() = handler != null

    /**
     * 注册返回拦截器并返回注销令牌。
     *
     * @param onBack 返回 true 表示已消费返回事件。
     */
    fun register(onBack: () -> Boolean): Any {
        handler = onBack
        return onBack
    }

    /** 仅当当前拦截器仍为 [token] 对应的实例时注销，避免误清新页面的注册。 */
    fun unregister(token: Any) {
        if (handler === token) handler = null
    }

    /** 根导航调用：返回 true 表示浮层已处理，禁止继续出栈。 */
    fun handleBack(): Boolean = handler?.invoke() == true
}

/** 根导航提供的返回拦截通道；未提供时（独立预览/测试）按无拦截处理。 */
val LocalBackInterceptor = staticCompositionLocalOf<BackInterceptorHolder?> { null }
