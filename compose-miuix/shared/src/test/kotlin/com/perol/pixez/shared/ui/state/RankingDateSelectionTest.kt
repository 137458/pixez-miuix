package com.perol.pixez.shared.ui.state

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 排行榜日期选择纯逻辑 [RankingDateSelection] 的边界守护：
 * 字符串解析、闰年换维、月末收敛与「不晚于今天」的上限收敛。
 */
class RankingDateSelectionTest {

    @Test
    fun `合法 ISO 日期解析为 LocalDate，非法与越界输入返回 null`() {
        assertEquals(LocalDate.of(2026, 12, 12), RankingDateSelection.parseOrNull("2026-12-12"))
        assertEquals(LocalDate.of(2020, 2, 29), RankingDateSelection.parseOrNull("2020-02-29"))
        assertNull(RankingDateSelection.parseOrNull(""))
        assertNull(RankingDateSelection.parseOrNull("2026-1-1"))
        assertNull(RankingDateSelection.parseOrNull("2026-13-01"))
        assertNull(RankingDateSelection.parseOrNull("2021-02-29"))
        assertNull(RankingDateSelection.parseOrNull("abc"))
    }

    @Test
    fun `LocalDate 格式化回 ISO 文本且与解析互为逆运算`() {
        assertEquals("2026-12-12", RankingDateSelection.format(LocalDate.of(2026, 12, 12)))
        assertEquals("2005-01-01", RankingDateSelection.format(LocalDate.of(2005, 1, 1)))
        val date = LocalDate.of(2024, 2, 29)
        assertEquals(date, RankingDateSelection.parseOrNull(RankingDateSelection.format(date)))
    }

    @Test
    fun `换年时 2 月 29 日收敛到合法月末`() {
        val leap = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDate.of(2023, 2, 28), RankingDateSelection.withYear(leap, 2023))
        assertEquals(LocalDate.of(2025, 2, 28), RankingDateSelection.withYear(leap, 2025))
        assertEquals(
            LocalDate.of(2028, 2, 29),
            RankingDateSelection.withYear(leap, 2028),
            "闰年仍保留 2 月 29 日",
        )
    }

    @Test
    fun `换月时 31 日收敛到目标月月末`() {
        val january31 = LocalDate.of(2026, 1, 31)
        assertEquals(LocalDate.of(2026, 2, 28), RankingDateSelection.withMonth(january31, 2))
        assertEquals(LocalDate.of(2026, 4, 30), RankingDateSelection.withMonth(january31, 4))
        assertEquals(LocalDate.of(2026, 1, 31), RankingDateSelection.withMonth(january31, 1))
        val leapJan31 = LocalDate.of(2024, 1, 31)
        assertEquals(LocalDate.of(2024, 2, 29), RankingDateSelection.withMonth(leapJan31, 2))
    }

    @Test
    fun `换日时按当月实际天数收敛`() {
        val february = LocalDate.of(2026, 2, 10)
        assertEquals(LocalDate.of(2026, 2, 28), RankingDateSelection.withDay(february, 31))
        assertEquals(LocalDate.of(2026, 2, 1), RankingDateSelection.withDay(february, 0))
        assertEquals(LocalDate.of(2026, 2, 15), RankingDateSelection.withDay(february, 15))
        val leapFebruary = LocalDate.of(2024, 2, 1)
        assertEquals(LocalDate.of(2024, 2, 29), RankingDateSelection.withDay(leapFebruary, 30))
    }

    @Test
    fun `晚于上限的日期收敛到上限，已在上限内的日期不变`() {
        val today = LocalDate.of(2026, 12, 12)
        assertEquals(today, RankingDateSelection.clampToLatest(LocalDate.of(2027, 1, 1), today))
        assertEquals(today, RankingDateSelection.clampToLatest(today, today))
        assertEquals(
            LocalDate.of(2026, 12, 11),
            RankingDateSelection.clampToLatest(LocalDate.of(2026, 12, 11), today),
        )
    }

    @Test
    fun `早于下限或晚于上限的日期贴到区间边界`() {
        val earliest = LocalDate.of(2005, 1, 1)
        val latest = LocalDate.of(2026, 12, 12)
        assertEquals(earliest, RankingDateSelection.clampToRange(LocalDate.of(1999, 6, 1), earliest, latest))
        assertEquals(latest, RankingDateSelection.clampToRange(LocalDate.of(2030, 1, 1), earliest, latest))
        assertEquals(
            LocalDate.of(2010, 5, 20),
            RankingDateSelection.clampToRange(LocalDate.of(2010, 5, 20), earliest, latest),
        )
    }

    @Test
    fun `年份区间从最早可选年份到今天所在年份`() {
        assertEquals(2005..2026, RankingDateSelection.selectableYears(LocalDate.of(2026, 12, 12)))
        assertEquals(2005..2024, RankingDateSelection.selectableYears(LocalDate.of(2024, 2, 29)))
    }

    @Test
    fun `今天所在年份的月份只到当月，往年月份覆盖全年`() {
        val december = LocalDate.of(2026, 12, 12)
        assertEquals(1..12, RankingDateSelection.selectableMonths(LocalDate.of(2026, 1, 1), december))
        assertEquals(1..12, RankingDateSelection.selectableMonths(LocalDate.of(2025, 12, 31), december))
        // 上限落在 5 月时，今天所在年份只能滚到 5 月，往年仍覆盖全年。
        val may = LocalDate.of(2026, 5, 9)
        assertEquals(1..5, RankingDateSelection.selectableMonths(LocalDate.of(2026, 1, 1), may))
        assertEquals(1..12, RankingDateSelection.selectableMonths(LocalDate.of(2025, 6, 1), may))
    }

    @Test
    fun `今天所在年月日只到今天，其余按当月实际天数`() {
        val latest = LocalDate.of(2026, 12, 12)
        assertEquals(1..12, RankingDateSelection.selectableDays(LocalDate.of(2026, 12, 1), latest))
        assertEquals(1..28, RankingDateSelection.selectableDays(LocalDate.of(2026, 2, 1), latest))
        assertEquals(1..29, RankingDateSelection.selectableDays(LocalDate.of(2024, 2, 1), latest))
        assertEquals(1..31, RankingDateSelection.selectableDays(LocalDate.of(2025, 1, 1), latest))
    }
}
