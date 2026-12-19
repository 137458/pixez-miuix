package com.perol.pixez.shared.ui.coui.component

import android.os.Build

/**
 * COUI 库的 API 能力门槛，集中一处便于升级时复核。
 *
 * 依据来自 AAR 字节码里的版本判断：`CouiDialogDefaults` 在 33 以上才提供凝光材质，
 * `MessageInputBar` 与 `CouiFloatingRenderer.standalone()` 需要 34。低于门槛时本工程自绘同版式平替，
 * 因此这些常量只决定「走库还是走自绘」，不改变页面语义。
 */

/** `Dialog` 凝光材质门槛（API 33）。 */
internal const val COUI_DIALOG_MATERIAL_MIN_SDK = 33

/** `MessageInputBar` 与 `CouiFloatingRenderer.standalone()` 门槛（API 34）。 */
internal const val COUI_MESSAGE_INPUT_MIN_SDK = 34

/** `NavigationBar` 三主体浮动渲染门槛（API 34）。 */
internal const val COUI_NAVIGATION_BAR_MIN_SDK = 34

/**
 * 根级浮动栏采样源只在官方浮动栏实际可能启用时创建。
 * 贴底栏和 API 31-33 的兼容栏都不需要窗口级 Backdrop。
 */
internal fun shouldCreateCouiFloatingBackdrop(
    sdkInt: Int,
    useFloatingBottomBar: Boolean,
): Boolean = useFloatingBottomBar && sdkInt >= COUI_NAVIGATION_BAR_MIN_SDK

internal fun shouldCreateCouiFloatingBackdrop(
    useFloatingBottomBar: Boolean,
): Boolean = shouldCreateCouiFloatingBackdrop(Build.VERSION.SDK_INT, useFloatingBottomBar)
