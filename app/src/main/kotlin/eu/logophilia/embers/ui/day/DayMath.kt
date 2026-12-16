package eu.logophilia.embers.ui.day

import eu.logophilia.embers.data.DailyTotals

internal const val DAY_TABLE_LABEL_WEIGHT = 1.05f
internal const val DAY_TABLE_DAY_WEIGHT = 0.72f

/** Currencies with a non-zero royalty on any of the three days, alphabetical by code. */
internal fun dailyRoyaltyCurrencies(days: List<DailyTotals>): List<String> =
    days.flatMap { it.royalties.keys }
        .filter { code -> days.any { (it.royalties[code] ?: 0.0) != 0.0 } }
        .distinct()
        .sorted()

/**
 * Maps a horizontal point in the Day table's content area to its day column.
 * The label column at the left is not a day target and returns null.
 */
internal fun dayColumnIndex(
    x: Float,
    width: Float,
    dayCount: Int = 3,
): Int? {
    if (width <= 0f || dayCount <= 0) return null
    val totalWeight = DAY_TABLE_LABEL_WEIGHT + DAY_TABLE_DAY_WEIGHT * dayCount
    val labelWidth = width * (DAY_TABLE_LABEL_WEIGHT / totalWeight)
    if (x < labelWidth || x > width) return null
    val dayWidth = width * (DAY_TABLE_DAY_WEIGHT / totalWeight)
    if (dayWidth <= 0f) return null
    return ((x - labelWidth) / dayWidth).toInt().coerceIn(0, dayCount - 1)
}
