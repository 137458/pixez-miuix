package com.perol.pixez.shared.ui.coui

import com.perol.pixez.shared.ui.coui.component.CouiSegmentVariant
import com.perol.pixez.shared.ui.coui.component.resolveCouiSegmentVariant
import com.perol.pixez.shared.ui.coui.page.shouldLoadCouiTabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分段栏变体解析与页签正文加载门控的纯逻辑约束。
 *
 * 变体只由整屏事实决定（尺寸档位、是否有正文采样源、是否有分段栏位于采样内容内部），
 * 不接受行位置参数，因此同一屏的上下两行必然得到同一个变体。
 */
class CouiSegmentVariantTest {

    @Test
    fun rowsOutsideSampledContentSampleTheSharedBackdrop() {
        assertEquals(
            CouiSegmentVariant(small = false, sampleBackdrop = true),
            resolveCouiSegmentVariant(
                small = false,
                sharedBackdropAvailable = true,
                anyRowInsideBackdropContent = false,
            ),
        )
        assertEquals(
            CouiSegmentVariant(small = true, sampleBackdrop = true),
            resolveCouiSegmentVariant(
                small = true,
                sharedBackdropAvailable = true,
                anyRowInsideBackdropContent = false,
            ),
        )
    }

    @Test
    fun rowInsideSampledContentMakesEveryRowOfTheScreenOpaque() {
        assertEquals(
            CouiSegmentVariant(small = false, sampleBackdrop = false),
            resolveCouiSegmentVariant(
                small = false,
                sharedBackdropAvailable = true,
                anyRowInsideBackdropContent = true,
            ),
        )
        assertEquals(
            CouiSegmentVariant(small = true, sampleBackdrop = false),
            resolveCouiSegmentVariant(
                small = true,
                sharedBackdropAvailable = true,
                anyRowInsideBackdropContent = true,
            ),
        )
    }

    @Test
    fun screenWithoutSharedBackdropStaysOpaque() {
        assertEquals(
            CouiSegmentVariant(small = false, sampleBackdrop = false),
            resolveCouiSegmentVariant(
                small = false,
                sharedBackdropAvailable = false,
                anyRowInsideBackdropContent = false,
            ),
        )
        assertEquals(
            CouiSegmentVariant(small = true, sampleBackdrop = false),
            resolveCouiSegmentVariant(
                small = true,
                sharedBackdropAvailable = false,
                anyRowInsideBackdropContent = true,
            ),
        )
    }

    @Test
    fun backdropIsSampledOnlyWhenEveryRowOfTheScreenCanSampleIt() {
        for (small in listOf(false, true)) {
            for (available in listOf(false, true)) {
                for (inside in listOf(false, true)) {
                    val variant = resolveCouiSegmentVariant(
                        small = small,
                        sharedBackdropAvailable = available,
                        anyRowInsideBackdropContent = inside,
                    )
                    assertEquals(small, variant.small)
                    assertEquals(available && !inside, variant.sampleBackdrop)
                }
            }
        }
    }

    @Test
    fun tabContentLoadsOnFirstVisitAndStaysLoadedAfterwards() {
        assertTrue(shouldLoadCouiTabContent(active = true, loadedOnce = false))
        assertTrue(shouldLoadCouiTabContent(active = false, loadedOnce = true))
        assertFalse(shouldLoadCouiTabContent(active = false, loadedOnce = false))
    }
}
