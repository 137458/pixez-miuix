package com.perol.pixez.shared.ui.state

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * 排行榜日期筛选的纯逻辑：输入字符串与 [LocalDate] 互转、年月日安全换维、上限收敛。
 *
 * MIUIX 与 COUI 两套日期选择器复用本实现，UI 层只负责呈现，不复制换算规则。
 * 换维度时按目标月实际天数收敛（2024-02-29 换到 2023 年得 2023-02-28），
 * 避免 withYear/withMonth 抛 DateTimeException。
 */
internal object RankingDateSelection {
    /** 排行榜可选的最早日期：Pixiv 排行榜数据自 2005 年起有记录。 */
    val earliestDate: LocalDate = LocalDate.of(2005, 1, 1)

    private val isoDate: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val isoDatePattern = Regex("""^\d{4}-\d{2}-\d{2}$""")

    /** 严格解析 YYYY-MM-DD；格式不符或日期不存在（如 2 月 30 日）返回 null。 */
    fun parseOrNull(input: String): LocalDate? {
        if (!input.matches(isoDatePattern)) return null
        return runCatching { LocalDate.parse(input, isoDate) }.getOrNull()
    }

    /** 格式化为排行榜接口与顶栏共用的 YYYY-MM-DD。 */
    fun format(date: LocalDate): String = date.format(isoDate)

    /** 换年；目标年不是闰年时 2 月 29 日收敛到 2 月 28 日。 */
    fun withYear(date: LocalDate, year: Int): LocalDate =
        ofClampedDay(year, date.monthValue, date.dayOfMonth)

    /** 换月；目标月天数不足时收敛到月末（1 月 31 日换 2 月得 2 月 28/29 日）。 */
    fun withMonth(date: LocalDate, month: Int): LocalDate =
        ofClampedDay(date.year, month, date.dayOfMonth)

    /** 换日；按当月实际天数收敛，超出部分落在月末。 */
    fun withDay(date: LocalDate, day: Int): LocalDate =
        ofClampedDay(date.year, date.monthValue, day)

    /** 不晚于 [latest]：未来日期收敛到上限，已在上限内的日期保持原值。 */
    fun clampToLatest(date: LocalDate, latest: LocalDate): LocalDate =
        if (date.isAfter(latest)) latest else date

    /** 收敛到 [earliest]..[latest] 闭区间；早于下限或晚于上限都贴到边界。 */
    fun clampToRange(date: LocalDate, earliest: LocalDate, latest: LocalDate): LocalDate = when {
        date.isBefore(earliest) -> earliest
        date.isAfter(latest) -> latest
        else -> date
    }

    /** 年份滚轮可选区间：最早可选年份到今天所在年份。 */
    fun selectableYears(latest: LocalDate): IntRange = earliestDate.year..latest.year

    /** 月份滚轮可选区间：今天所在年份只到当月，其余年份 1..12。 */
    fun selectableMonths(date: LocalDate, latest: LocalDate): IntRange =
        if (date.year == latest.year) 1..latest.monthValue else 1..12

    /** 日滚轮可选区间：今天所在年月只到今天，其余按该月实际天数。 */
    fun selectableDays(date: LocalDate, latest: LocalDate): IntRange =
        if (date.year == latest.year && date.monthValue == latest.monthValue) {
            1..latest.dayOfMonth
        } else {
            1..date.lengthOfMonth()
        }

    private fun ofClampedDay(year: Int, month: Int, day: Int): LocalDate {
        val lastDay = YearMonth.of(year, month).lengthOfMonth()
        return LocalDate.of(year, month, day.coerceIn(1, lastDay))
    }
}
