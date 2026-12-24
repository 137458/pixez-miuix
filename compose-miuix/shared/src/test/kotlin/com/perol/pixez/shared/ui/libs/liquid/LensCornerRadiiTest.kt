package com.perol.pixez.shared.ui.libs.liquid

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.components.SquircleShape
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LensCornerRadiiTest {

    private val density = Density(density = 2f)

    @Test
    fun `squircle shape resolves equal corner radii clamped to half min dimension`() {
        val regular = resolveLensCornerRadii(
            shape = SquircleShape(16.dp),
            sizePx = Size(120f, 80f),
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertNotNull(regular, "SquircleShape 必须返回四角像素半径以启用折射透镜")
        assertContentEquals(floatArrayOf(32f, 32f, 32f, 32f), regular)

        val clamped = resolveLensCornerRadii(
            shape = SquircleShape(30.dp),
            sizePx = Size(120f, 80f),
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertNotNull(clamped)
        assertContentEquals(floatArrayOf(40f, 40f, 40f, 40f), clamped)
    }

    @Test
    fun `rounded corner shape mirrors start and end radii in rtl`() {
        val shape = RoundedCornerShape(
            topStart = 4.dp,
            topEnd = 10.dp,
            bottomEnd = 14.dp,
            bottomStart = 6.dp,
        )
        val ltr = resolveLensCornerRadii(shape, Size(200f, 100f), LayoutDirection.Ltr, density)
        val rtl = resolveLensCornerRadii(shape, Size(200f, 100f), LayoutDirection.Rtl, density)
        assertNotNull(ltr)
        assertNotNull(rtl)
        assertContentEquals(floatArrayOf(8f, 20f, 28f, 12f), ltr)
        assertContentEquals(floatArrayOf(20f, 8f, 12f, 28f), rtl)
    }

    @Test
    fun `non rounded shape returns null`() {
        assertNull(
            resolveLensCornerRadii(RectangleShape, Size(100f, 100f), LayoutDirection.Ltr, density),
        )
    }
}
