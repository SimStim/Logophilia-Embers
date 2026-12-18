package eu.logophilia.embers.data.sync

import eu.logophilia.embers.data.db.SyncStateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncCooldownTest {

    private val last = 1_000_000L

    @Test
    fun `debug unit-test build uses the one-minute cooldown`() {
        assertEquals(60_000L, SyncEngine.MIN_INTERVAL_MS)
    }

    @Test
    fun `no state means no cooldown`() {
        assertNull(nextSyncAt(null))
    }

    @Test
    fun `an unfinished backfill is always eligible`() {
        val state = SyncStateEntity(
            lastSyncAt = last,
            lastSyncDurationMs = 10_000L,
            backfillComplete = false,
        )

        assertNull(nextSyncAt(state))
    }

    @Test
    fun `a run that never finished has no cooldown`() {
        val state = SyncStateEntity(backfillComplete = true)

        assertNull(nextSyncAt(state))
    }

    @Test
    fun `the full interval starts when the run finishes`() {
        val state = SyncStateEntity(lastSyncAt = last, backfillComplete = true)

        assertEquals(last + SyncEngine.MIN_INTERVAL_MS, nextSyncAt(state))
    }

    @Test
    fun `the run's own duration does not shorten the wait`() {
        val state = SyncStateEntity(
            lastSyncAt = last,
            lastSyncDurationMs = SyncEngine.MIN_INTERVAL_MS / 4,
            backfillComplete = true,
        )

        assertEquals(last + SyncEngine.MIN_INTERVAL_MS, nextSyncAt(state))
    }

    @Test
    fun `a run longer than the interval still waits the full interval`() {
        val state = SyncStateEntity(
            lastSyncAt = last,
            lastSyncDurationMs = SyncEngine.MIN_INTERVAL_MS * 2,
            backfillComplete = true,
        )

        assertEquals(last + SyncEngine.MIN_INTERVAL_MS, nextSyncAt(state))
    }
}
