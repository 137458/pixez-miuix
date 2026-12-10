package com.perol.pixez.shared.ui.navigation

import com.perol.pixez.shared.ui.navigation.animation.TransitionTarget
import com.perol.pixez.shared.ui.navigation.animation.TransitionTargetKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** 首页顶部高频入口必须与设置页一样拥有稳定的通用容器转场目标。 */
class ContainerTransitionTargetsTest {

    @Test
    fun `登录、推荐作者与小说浏览映射为稳定的通用容器目标`() {
        assertEquals(
            TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.LOGIN),
            Config.Login.toTransitionTarget(),
        )
        assertEquals(
            TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.RECOM_USER_LIST),
            Config.RecomUserList.toTransitionTarget(),
        )
        assertEquals(
            TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.NOVEL),
            Config.Novel.toTransitionTarget(),
        )
    }

    @Test
    fun `新增容器目标标识与既有目标和彼此之间均不冲突`() {
        val newIds = listOf(
            ContainerTargetIds.LOGIN,
            ContainerTargetIds.RECOM_USER_LIST,
            ContainerTargetIds.NOVEL,
        )
        assertEquals(newIds.size, newIds.distinct().size, "新增容器目标必须彼此唯一")
        assertNotEquals(newIds[0], ContainerTargetIds.SETTINGS)
        assertNotEquals(newIds[1], ContainerTargetIds.SEARCH)
        assertNotEquals(newIds[2], ContainerTargetIds.HISTORY)
    }
}
