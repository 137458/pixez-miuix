package com.perol.pixez.shared.ui.navigation

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class MainBottomBarStyleTest {

    @Test
    fun `fromStorageValue maps known codes and falls back to Glass`() {
        assertEquals(MiuixBottomBarStyle.Glass, MiuixBottomBarStyle.fromStorageValue(0))
        assertEquals(MiuixBottomBarStyle.IosLiquidGlass, MiuixBottomBarStyle.fromStorageValue(1))
        assertEquals(MiuixBottomBarStyle.Glass, MiuixBottomBarStyle.fromStorageValue(-1))
        assertEquals(MiuixBottomBarStyle.Glass, MiuixBottomBarStyle.fromStorageValue(99))
    }

    @Test
    fun `resolveMiuixBottomBarMode distinguishes fixed, glass and ios styles`() {
        assertEquals(
            MiuixBottomBarMode.Fixed,
            resolveMiuixBottomBarMode(isFloating = false, style = MiuixBottomBarStyle.Glass),
        )
        assertEquals(
            MiuixBottomBarMode.Fixed,
            resolveMiuixBottomBarMode(isFloating = false, style = MiuixBottomBarStyle.IosLiquidGlass),
        )
        assertEquals(
            MiuixBottomBarMode.Glass,
            resolveMiuixBottomBarMode(isFloating = true, style = MiuixBottomBarStyle.Glass),
        )
        assertEquals(
            MiuixBottomBarMode.IosLiquidGlass,
            resolveMiuixBottomBarMode(isFloating = true, style = MiuixBottomBarStyle.IosLiquidGlass),
        )
    }

    @Test
    fun `resolveBottomBarContentPadding prefers measured height for miuix and keeps safe fallbacks`() {
        // 侧栏显示或底栏隐藏时统一回落 16.dp
        assertEquals(
            16.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = false,
                showNavigationRail = true,
                barVisible = true,
                isFloating = true,
                measuredHeightDp = 96.dp,
            ),
        )
        assertEquals(
            16.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = false,
                showNavigationRail = false,
                barVisible = false,
                isFloating = true,
                measuredHeightDp = 96.dp,
            ),
        )
        // MIUIX 已测出真实高度时优先使用测量值 + 8.dp 呼吸间距
        assertEquals(
            104.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = false,
                showNavigationRail = false,
                barVisible = true,
                isFloating = true,
                measuredHeightDp = 96.dp,
            ),
        )
        // 未测出高度时使用首帧兜底
        assertEquals(
            100.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = false,
                showNavigationRail = false,
                barVisible = true,
                isFloating = true,
                measuredHeightDp = 0.dp,
            ),
        )
        assertEquals(
            68.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = false,
                showNavigationRail = false,
                barVisible = true,
                isFloating = false,
                measuredHeightDp = 0.dp,
            ),
        )
        // COUI 保持原有固定预留，不受 MIUIX 动态测量影响
        assertEquals(
            100.dp,
            resolveBottomBarContentPadding(
                isCouiSkin = true,
                showNavigationRail = false,
                barVisible = true,
                isFloating = true,
                measuredHeightDp = 120.dp,
            ),
        )
    }
}
