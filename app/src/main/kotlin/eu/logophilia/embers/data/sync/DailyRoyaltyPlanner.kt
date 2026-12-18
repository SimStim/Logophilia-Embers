package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Decides which days need a one-day `marketplaceOverviewV2` request.
 *
 * Today is always fetched: a day is still being revised while it is current.
 * A past day is fetched until it has had its consolidated fetch ([finalizedDays],
 * made once it is [DailyConsolidationPolicy.CONSOLIDATE_AFTER_DAYS] days old);
 * after that it is left alone until it reaches the settlement cutoff, when it
 * is fetched once more and [settledDays] records it.
 *
 * The same settlement cutoff is also the hard cap on how far back a backfill
 * may reach: no request is ever planned for a day before
 * [SettlementPolicy.settledThrough]. Older data is left to the settlement
 * paths, which keeps a first-install sync short.
 *
 * A gap is closed one day before its first day. That overlap catches the day
 * that was fetched while it was still current and may have arrived incomplete,
 * but never crosses the hard cap.
 */
internal fun planDailyRoyalties(
    today: LocalDate,
    activityDays: Set<LocalDate>,
    fetchedDays: Set<LocalDate>,
    finalizedDays: Set<LocalDate>,
    settledDays: Set<LocalDate>,
): List<LocalDate> {
    val settleThrough = SettlementPolicy.settledThrough(today)
    val consolidatedThrough = DailyConsolidationPolicy.consolidatedThrough(today)
    val yesterday = today.minusDays(1)
    // The settlement cutoff doubles as the backfill hard cap.
    val history = (activityDays + fetchedDays)
        .filter { !it.isBefore(settleThrough) }
    val oldest = history.minOrNull() ?: return listOf(today)

    val needed = sortedSetOf<LocalDate>()
    for (date in history) {
        if (date >= today) continue
        val unsettled = date <= settleThrough && date !in settledDays
        if (date !in fetchedDays || date !in finalizedDays || unsettled) {
            needed += date
        }
    }

    // The current day's request also updates the previous day, but only until
    // that day has had its post-end fetch. If the workbook has not arrived yet,
    // the previous day is still requested because the royalty endpoint may have
    // it first.
    if (yesterday !in finalizedDays) needed += yesterday

    // Only missing or not-yet-final days older than the consolidation window
    // overlap backwards. The yesterday/two-days-ago entries are the routine
    // unfinalized fetch, not a gap; a day merely due for settlement is already
    // known and has a complete value.
    val overlap = needed.filter { date ->
        date.isBefore(consolidatedThrough) && date !in settledDays &&
            (date !in fetchedDays || date !in finalizedDays)
    }
    for (run in contiguousRuns(overlap)) {
        val extra = run.first().minusDays(1)
        if (!extra.isBefore(oldest) && extra < today &&
            (extra !in settledDays || extra !in fetchedDays)
        ) {
            needed += extra
        }
    }

    // Newest first: on a first backfill the Day card fills its three columns
    // before the older history is requested.
    return listOf(today) + needed.sortedDescending()
}

/**
 * Old activity days whose daily royalty rows still need their final settlement
 * fetch. These are strictly before the same [SettlementPolicy.settledThrough]
 * cutoff as the hard cap (the cap day itself is handled by the routine daily
 * planner); newest first so recent history fills first.
 */
internal fun planDailyRoyaltySettlement(
    today: LocalDate,
    activityDays: Set<LocalDate>,
    settledDays: Set<LocalDate>,
): List<LocalDate> {
    val settleThrough = SettlementPolicy.settledThrough(today)
    return activityDays
        .filter { it.isBefore(settleThrough) && it !in settledDays }
        .sortedDescending()
}

private fun contiguousRuns(days: List<LocalDate>): List<List<LocalDate>> {
    if (days.isEmpty()) return emptyList()
    val runs = mutableListOf<MutableList<LocalDate>>()
    for (day in days.distinct().sorted()) {
        val current = runs.lastOrNull()
        if (current != null && current.last().plusDays(1) == day) {
            current += day
        } else {
            runs += mutableListOf(day)
        }
    }
    return runs
}
