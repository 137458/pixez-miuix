package com.perol.pixez.shared.ui.navigation.animation

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageTransitionAnchorsTest {

    private val registry = SharedBoundsRegistry()
    private val target = TransitionTarget(TransitionTargetKind.Illust, 42L)
    private val listPage = Any()
    private val detailPage = Any()
    private val otherPage = Any()
    private val container = Rect(0f, 0f, 540f, 1080f)
    private val openingRect = Rect(24f, 120f, 204f, 360f)
    private val otherRect = Rect(300f, 520f, 500f, 780f)
    private val sourceOwner = Any()

    @Test
    fun `captured opening card survives disposal and unrelated duplicate on another page`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        registerCard(otherPage, otherRect, activateOwner = true)

        assertEquals(openingRect, returnAnchor()?.card?.rect)
    }

    @Test
    fun `current live source card position supersedes captured opening position`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        registerCard(otherPage, otherRect, activateOwner = true)
        val restoredRect = Rect(28f, 320f, 208f, 560f)
        registerCard(listPage, restoredRect)

        assertEquals(restoredRect, returnAnchor()?.card?.rect)
    }

    @Test
    fun `stack layers resolve the opening target from the source page only`() {
        openFromList()
        registerCard(otherPage, otherRect, activateOwner = true)

        val openingAnchor = registry.resolveTransitionPageAnchor(
            targetCandidates = listOf(target),
            containerBounds = container,
            pageKey = detailPage,
            frontPageKey = detailPage,
            direction = com.arkivanov.decompose.extensions.compose.stack.animation.Direction.ENTER_FRONT,
        )
        val returningAnchor = registry.resolveTransitionPageAnchor(
            targetCandidates = listOf(target),
            containerBounds = container,
            pageKey = listPage,
            frontPageKey = detailPage,
            direction = com.arkivanov.decompose.extensions.compose.stack.animation.Direction.ENTER_BACK,
        )

        assertEquals(openingRect, openingAnchor?.card?.rect)
        assertEquals(openingRect, returningAnchor?.card?.rect)
    }

    @Test
    fun `opening from a page with its own navigation target still captures the card`() {
        val sourceRouteTarget = TransitionTarget(TransitionTargetKind.User, 731L)
        registry.syncStackPages(listPage, emptyList(), container, activeTarget = sourceRouteTarget)
        registerCard(listPage, openingRect, sourceOwner, activateOwner = true)
        val firstFrameAnchor = registry.resolveTransitionPageAnchor(
            targetCandidates = listOf(target),
            containerBounds = container,
            pageKey = detailPage,
            frontPageKey = detailPage,
            direction = com.arkivanov.decompose.extensions.compose.stack.animation.Direction.ENTER_FRONT,
        )
        syncDetail()

        assertEquals(openingRect, firstFrameAnchor?.card?.rect)
        assertEquals(openingRect, returnAnchor()?.card?.rect)
    }

    @Test
    fun `detached opening card snapshot is invalid after container resize`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        val resizedContainer = Rect(0f, 0f, 840f, 1080f)
        syncDetail(containerBounds = resizedContainer)

        assertNull(returnAnchor(bounds = resizedContainer))
    }

    @Test
    fun `snapshot from another source page cannot drive return`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        registerCard(otherPage, otherRect, activateOwner = true)

        assertNull(returnAnchor(sourcePage = otherPage))
    }

    @Test
    fun `detail opened without a card never becomes eligible from a later card`() {
        registry.syncStackPages(listPage, emptyList(), container, activeTarget = null)
        syncDetail()
        registerCard(listPage, openingRect)

        assertNull(returnAnchor())
    }

    @Test
    fun `ordinary pop preserves source snapshot across repeated list sync until settlement`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        registerCard(otherPage, otherRect, activateOwner = true)

        registry.syncStackPages(listPage, emptyList(), container, activeTarget = null)
        registry.syncStackPages(listPage, emptyList(), container, activeTarget = null)
        assertEquals(openingRect, returnAnchor()?.card?.rect)

        registry.onPageTransitionSettled(fromPageKey = detailPage, toPageKey = listPage)

        assertNull(returnAnchor())
    }

    @Test
    fun `reopening the same route without a source after gesture pop cannot reuse the previous snapshot`() {
        openFromList()
        registry.removeTargetOwner(target, sourceOwner, pageKey = listPage)
        registry.syncStackPages(listPage, emptyList(), container, activeTarget = null)

        syncDetail()

        assertNull(returnAnchor())
    }

    @Test
    fun `replacing the stack discards anchors whose source and detail both disappeared`() {
        openFromList()
        registry.syncStackPages(otherPage, emptyList(), container, activeTarget = null)

        assertNull(returnAnchor())
    }

    @Test
    fun `nested detail keeps its parent anchor until the parent also leaves`() {
        openFromList()
        registerCard(detailPage, otherRect, activateOwner = true)
        registry.syncStackPages(otherPage, listOf(listPage, detailPage), container, activeTarget = target)
        syncDetail()
        registry.onPageTransitionSettled(otherPage, detailPage)

        assertEquals(openingRect, returnAnchor()?.card?.rect)
    }

    @Test
    fun `swiping to another visible illust in source page lands on the displayed illust card`() {
        openFromList()
        val swipedTarget = TransitionTarget(TransitionTargetKind.Illust, 99L)
        val swipedRect = Rect(420f, 360f, 660f, 680f)
        registry.putTarget(
            target = swipedTarget,
            rect = swipedRect,
            owner = Any(),
            activateOwner = false,
            pageKey = listPage,
        )

        val resolved = registry.resolvePageAnchor(
            targetCandidates = listOf(swipedTarget, target),
            containerBounds = container,
            sourcePageKey = listPage,
            closingPageKey = detailPage,
        )

        assertEquals(swipedTarget, resolved?.target)
        assertEquals(swipedRect, resolved?.card?.rect)
    }

    @Test
    fun `swiping to an offscreen illust degrades instead of landing back on the opening card`() {
        openFromList()
        val swipedTarget = TransitionTarget(TransitionTargetKind.Illust, 199L)

        val resolved = registry.resolvePageAnchor(
            targetCandidates = listOf(swipedTarget, target),
            containerBounds = container,
            sourcePageKey = listPage,
            closingPageKey = detailPage,
        )

        assertNull(resolved)
    }

    private fun openFromList() {
        registry.syncStackPages(listPage, emptyList(), container, activeTarget = null)
        registerCard(listPage, openingRect, sourceOwner, activateOwner = true)
        syncDetail()
        assertEquals(openingRect, returnAnchor()?.card?.rect)
    }

    private fun syncDetail(containerBounds: Rect = container) {
        registry.syncStackPages(detailPage, listOf(listPage), containerBounds, activeTarget = target)
    }

    private fun returnAnchor(
        bounds: Rect = container,
        sourcePage: Any = listPage,
    ): ResolvedTargetAnchor? = registry.resolvePageAnchor(
        targetCandidates = listOf(target),
        containerBounds = bounds,
        sourcePageKey = sourcePage,
        closingPageKey = detailPage,
    )

    private fun registerCard(
        pageKey: Any,
        rect: Rect,
        owner: Any = Any(),
        activateOwner: Boolean = false,
    ) {
        registry.putTarget(
            target = target,
            rect = rect,
            owner = owner,
            activateOwner = activateOwner,
            pageKey = pageKey,
        )
    }
}
