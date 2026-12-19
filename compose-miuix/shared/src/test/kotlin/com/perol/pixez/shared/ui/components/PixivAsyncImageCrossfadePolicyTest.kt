package com.perol.pixez.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class PixivAsyncImageCrossfadePolicyTest {

    @Test
    fun `zero requested duration disables crossfade`() {
        assertEquals(
            0,
            resolvePixivImageCrossfadeMillis(
                requestedMillis = 0,
                hasThumbnail = false,
                memoryCacheCommitCount = 0,
            ),
        )
    }

    @Test
    fun `thumbnail and memory rebind keep crossfade disabled`() {
        assertEquals(
            0,
            resolvePixivImageCrossfadeMillis(
                requestedMillis = 200,
                hasThumbnail = true,
                memoryCacheCommitCount = 0,
            ),
        )
        assertEquals(
            0,
            resolvePixivImageCrossfadeMillis(
                requestedMillis = 200,
                hasThumbnail = false,
                memoryCacheCommitCount = 1,
            ),
        )
    }

    @Test
    fun `positive duration remains enabled for a normal uncached image`() {
        assertEquals(
            200,
            resolvePixivImageCrossfadeMillis(
                requestedMillis = 200,
                hasThumbnail = false,
                memoryCacheCommitCount = 0,
            ),
        )
    }
}
