package com.perol.pixez.shared.ui.navigation.animation

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates

/** Coordinates for resolving a transition anchor in its owning navigation page. */
internal class TransitionPageCoordinates(
    val pageKey: Any,
    private val containerBounds: () -> Rect,
) {
    var coordinates: LayoutCoordinates? by mutableStateOf<LayoutCoordinates?>(null)

    /** Converts an element's current position to stationary window coordinates. */
    fun stationaryWindowRect(source: LayoutCoordinates): Rect? {
        val pageCoordinates = coordinates?.takeIf { it.isAttached } ?: return null
        if (!source.isAttached || source.size.width <= 0 || source.size.height <= 0) return null

        val pageOrigin = containerBounds().topLeft
        val topLeft = pageCoordinates.localPositionOf(
            sourceCoordinates = source,
            relativeToSource = Offset.Zero,
            includeMotionFrameOfReference = true,
        ) + pageOrigin
        val bottomRight = pageCoordinates.localPositionOf(
            sourceCoordinates = source,
            relativeToSource = Offset(source.size.width.toFloat(), source.size.height.toFloat()),
            includeMotionFrameOfReference = true,
        ) + pageOrigin

        return Rect(topLeft, bottomRight).takeIf { it.width > 0f && it.height > 0f }
    }
}

internal val LocalTransitionPageCoordinates = compositionLocalOf<TransitionPageCoordinates?> { null }
