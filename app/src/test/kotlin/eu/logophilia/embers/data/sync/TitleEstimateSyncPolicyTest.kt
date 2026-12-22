package eu.logophilia.embers.data.sync

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleEstimateSyncPolicyTest {

    private val month = YearMonth.of(2026, 9)
    private val zone = ZoneOffset.UTC

    private fun at(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().plusSeconds(12 * 3600).toEpochMilli()

    @Test
    fun `a missing timestamp is not complete`() {
        assertFalse(TitleEstimateSyncPolicy.isMonthComplete(month, null, zone))
    }

    @Test
    fun `a fetch made during the month is not complete`() {
        assertFalse(
            TitleEstimateSyncPolicy.isMonthComplete(
                month,
                at(LocalDate.of(2026, 9, 30)),
                zone,
            ),
        )
    }

    @Test
    fun `a fetch made after the month ends is complete`() {
        assertTrue(
            TitleEstimateSyncPolicy.isMonthComplete(
                month,
                at(LocalDate.of(2026, 10, 1)),
                zone,
            ),
        )
    }

    @Test
    fun `the zone of the completion timestamp is respected`() {
        val instant = Instant.parse("2026-10-01T01:00:00Z")
        assertTrue(
            TitleEstimateSyncPolicy.isMonthComplete(
                month,
                instant.toEpochMilli(),
                ZoneOffset.UTC,
            ),
        )
        assertFalse(
            TitleEstimateSyncPolicy.isMonthComplete(
                month,
                instant.toEpochMilli(),
                ZoneOffset.ofHours(-2),
            ),
        )
    }
}
