package eu.logophilia.embers.ui.day

import eu.logophilia.embers.data.DailyTotals

/** Currencies with a non-zero royalty on any of the three days, largest total first. */
internal fun dailyRoyaltyCurrencies(days: List<DailyTotals>): List<String> =
    days.flatMap { it.royalties.keys }
        .filter { code -> days.any { (it.royalties[code] ?: 0.0) != 0.0 } }
        .distinct()
        .sortedByDescending { code -> days.sumOf { it.royalties[code] ?: 0.0 } }
