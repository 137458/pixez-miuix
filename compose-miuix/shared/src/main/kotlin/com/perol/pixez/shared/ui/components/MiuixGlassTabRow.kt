package com.perol.pixez.shared.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * MIUIX 玻璃分段标签行统一入口：全应用标签行只走这一个实现。
 *
 * [backdrop] 非空时渲染 [GlassSegmentedTabRow]；为空时降级为 [TabRowWithContour]。
 * 降级发生在两类场景：Android < API 33 无 RuntimeShader（[rememberBlurBackdrop] 返回 null，
 * 页面采样源随之为空），或调用方显式传 null（如玻璃抽屉内部，页面采样源不覆盖抽屉宿主）。
 * 水平内边距由调用方按所在容器给出（页面 16.dp、筛选抽屉 12.dp），本组件只负责占满宽度。
 *
 * @param tabs 标签文案
 * @param selectedTabIndex 当前选中项
 * @param onTabSelected 选中回调
 * @param modifier 外部修饰符（内边距、宽度上限等）
 * @param backdrop 玻璃材质采样源，默认取页面级 [LocalBackdrop]
 */
@Composable
fun MiuixGlassTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = LocalBackdrop.current,
) {
    if (backdrop != null) {
        GlassSegmentedTabRow(
            tabs = tabs,
            selectedIndex = selectedTabIndex,
            onSelect = onTabSelected,
            backdrop = backdrop,
            modifier = modifier.fillMaxWidth(),
        )
    } else {
        TabRowWithContour(
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            onTabSelected = onTabSelected,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/**
 * 位于页面内容区内部的玻璃标签行。
 *
 * 页面内容区自身是 page backdrop 的采样源（Modifier.blurBackdropSource），标签行位于其中，
 * 若直接采样 page backdrop，采样图层会把标签行自身录进去（自采样）。标签行处在布局流里，
 * 不与任何内容重叠，其背后只有页面底色，因此这里在标签行背后铺一层与行同尺寸、只画页面底色的
 * 采样源供玻璃材质采样，采样结果与直接采样页面一致且不包含标签行自身。
 *
 * @param sceneColor 标签行背后的页面底色
 */
@Composable
fun MiuixGlassTabRowInContent(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    sceneColor: Color = MiuixTheme.colorScheme.surface,
) {
    if (!isRuntimeShaderSupported()) {
        MiuixGlassTabRow(
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            onTabSelected = onTabSelected,
            modifier = modifier,
            backdrop = null,
        )
        return
    }
    val scene = rememberLayerBackdrop(backgroundColor = sceneColor)
    Box(modifier = modifier) {
        Box(modifier = Modifier.matchParentSize().layerBackdrop(scene))
        MiuixGlassTabRow(
            tabs = tabs,
            selectedTabIndex = selectedTabIndex,
            onTabSelected = onTabSelected,
            backdrop = scene,
        )
    }
}
