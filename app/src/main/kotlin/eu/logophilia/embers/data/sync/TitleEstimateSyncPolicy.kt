package eu.logophilia.embers.data.sync

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Decides whether a monthly title-estimate completion timestamp is final for
 * catch-up purposes.
 *
 * The monthly endpoints always request the whole month, but a fetch made while
 * the month is still current can only return the days available so far. A
 * month therefore counts as complete once a successful fetch landed after that
 * month ended; otherwise the next sync after the month closes refreshes it once.
 */
internal object TitleEstimateSyncPolicy {

    fun isMonthComplete(
        month: YearMonth,
        fetchedAt: Long?,
        zone: ZoneId,
    ): Boolean {
        if (fetchedAt == null) return false
        val fetchedOn = Instant.ofEpochMilli(fetchedAt).atZone(zone).toLocalDate()
        return fetchedOn.isAfter(month.atEndOfMonth())
    }
}
