package com.perol.pixez.shared.ui.components

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * Extra bottom space reserved for the main navigation chrome.
 * Secondary routes keep a small breathing room instead of inheriting the main bar height.
 */
val LocalBottomBarContentPadding = compositionLocalOf { 16.dp }

/**
 * 当前一级标签页是否处于 Pager 可见页。
 *
 * 一级页会同时组合全部标签（保留滚动位置与缓存），但只有可见页允许向外层登记
 * 浮动底栏的玻璃采样源，避免离屏页面互相覆盖采样对象。
 */
val LocalMainTabPageActive = compositionLocalOf { true }

/**
 * 主页作用域内共享的“是否已弹过登录引导弹窗”状态槽。
 *
 * 未提供时为 null（单页独立预览/测试场景），由 [MainContent] 统一提供时可确保推荐页与动态页
 * 在同一次未登录会话中最多弹出一次登录提示。
 */
internal val LocalMainLoginPromptedState = compositionLocalOf<MutableState<Boolean>?> { null }
