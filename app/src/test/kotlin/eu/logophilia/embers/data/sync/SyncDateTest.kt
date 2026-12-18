package eu.logophilia.embers.data.sync

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncDateTest {

    @Test
    fun `sync today follows the device system timezone like the views`() {
        // 01:35 on 18 December in New York is still 22:35 on 17 December in LA.
        val instant = Instant.parse("2026-12-18T06:35:00Z")
        val newYork = Clock.fixed(instant, ZoneId.of("America/New_York"))
        val losAngeles = Clock.fixed(instant, ZoneId.of("America/Los_Angeles"))

        assertEquals(LocalDate.of(2026, 12, 18), currentSyncDate(newYork))
        assertEquals(LocalDate.of(2026, 12, 17), currentSyncDate(losAngeles))
    }
}
