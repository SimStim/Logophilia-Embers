package eu.logophilia.embers.data.sync

import java.time.LocalDate

/**
 * Fetch policy for Author Central Sales Rank history.
 *
 * A checked ASIN normally asks for a rolling 65-day window on a daily check;
 * after a longer gap the start widens to the last successful check (with one
 * day of overlap), and the initial full-history pass still uses Author
 * Central's 2009-10-01 floor for new ASINs. The whole rank phase is gated to
 * one check per 24 hours so frequent manual syncs do not keep asking Amazon for
 * the same history.
 */
internal object SalesRankPolicy {

    /** Rolling refresh window for already-checked ASINs. */
    const val REFRESH_WINDOW_DAYS = 65L

    /** Minimum time between rank fetches. */
    const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    /** One extra day of overlap for timezone differences on catch-up. */
    const val CATCH_UP_OVERLAP_DAYS = 1L

    /** First day of the rolling refresh window ending at [today]. */
    fun windowStart(today: LocalDate): LocalDate =
        today.minusDays(REFRESH_WINDOW_DAYS)

    /**
     * First day to request for checked ASINs. Recent checks keep the normal
     * rolling window; an older last successful check widens it to cover the
     * unobserved gap with one day of overlap. A missing date keeps the normal
     * window.
     */
    fun refreshStart(lastCheckDate: LocalDate?, today: LocalDate): LocalDate {
        val normal = windowStart(today)
        if (lastCheckDate == null) return normal
        return minOf(normal, lastCheckDate.minusDays(CATCH_UP_OVERLAP_DAYS))
    }

    /**
     * True when the rank phase may fetch again. A missing timestamp means no
     * check has happened yet; a clock moved backwards also triggers a check.
     */
    fun isCheckDue(lastCheckAt: Long?, now: Long): Boolean =
        lastCheckAt == null || now < lastCheckAt ||
            now - lastCheckAt >= CHECK_INTERVAL_MS
}
