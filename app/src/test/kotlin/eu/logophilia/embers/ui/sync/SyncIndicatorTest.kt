package eu.logophilia.embers.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncIndicatorTest {

    private fun state(
        connected: Boolean = true,
        syncing: Boolean = false,
        hasProgress: Boolean = false,
        coolingDown: Boolean = false,
        unmetered: Boolean = true,
        failed: Boolean = false,
    ) = syncIndicatorState(
        connected = connected,
        syncing = syncing,
        hasProgress = hasProgress,
        coolingDown = coolingDown,
        unmetered = unmetered,
        failed = failed,
    )

    @Test
    fun `a ready account shows active ink`() {
        assertEquals(SyncIndicatorState.AVAILABLE, state())
    }

    @Test
    fun `a run in flight spins even between progress phases`() {
        assertEquals(SyncIndicatorState.SYNCING, state(syncing = true, hasProgress = false))
        assertEquals(SyncIndicatorState.SYNCING, state(syncing = true, failed = true))
    }

    @Test
    fun `no session, metered link or active progress is unavailable`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(connected = false))
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(unmetered = false))
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(hasProgress = true))
    }

    @Test
    fun `the hour after a success is unavailable`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(coolingDown = true))
    }

    @Test
    fun `a failure greys out until the next attempt`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(failed = true))
    }
}
