package com.perol.pixez.shared.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 一级标签目录（nav13）回归：目录表是 MAIN_TAB_ORDER 的唯一来源。
 */
class MainTabCatalogTest {

    private val descriptors get() = MAIN_TAB_DESCRIPTORS

    @Test
    fun `目录表与 MAIN_TAB_ORDER 同序同长`() {
        assertEquals(
            RootComponent.MAIN_TAB_ORDER.size,
            descriptors.size,
            "目录表长度必须与 MAIN_TAB_ORDER 一致",
        )
        assertEquals(
            RootComponent.MAIN_TAB_ORDER,
            descriptors.map { it.tab },
            "目录表顺序即 Pager 页序，必须与 MAIN_TAB_ORDER 完全一致",
        )
    }

    @Test
    fun `每个一级标签都有目录条目且不重复`() {
        assertEquals(
            RootComponent.MainTab.entries.toSet(),
            descriptors.map { it.tab }.toSet(),
            "新增一级标签必须同时登记目录条目，否则该页无法被渲染",
        )
        assertEquals(
            descriptors.size,
            descriptors.map { it.tab }.distinct().size,
            "同一标签不得出现两条目录条目",
        )
        assertEquals(5, descriptors.size, "本项目一级标签固定为 5 个")
    }

}
