package eu.logophilia.embers.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncIndicatorTest {

    private fun state(
        connected: Boolean = true,
        needsReconnect: Boolean = false,
        syncing: Boolean = false,
        hasProgress: Boolean = false,
        coolingDown: Boolean = false,
        unmetered: Boolean = true,
    ) = syncIndicatorState(
        connected = connected,
        needsReconnect = needsReconnect,
        syncing = syncing,
        hasProgress = hasProgress,
        coolingDown = coolingDown,
        unmetered = unmetered,
    )

    @Test
    fun `a ready account shows active ink`() {
        assertEquals(SyncIndicatorState.AVAILABLE, state())
    }

    @Test
    fun `a run in flight spins even between progress phases`() {
        assertEquals(SyncIndicatorState.SYNCING, state(syncing = true, hasProgress = false))
        assertEquals(SyncIndicatorState.SYNCING, state(syncing = true, coolingDown = true))
    }

    @Test
    fun `no session, metered link or active progress is unavailable`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(connected = false))
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(unmetered = false))
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(hasProgress = true))
    }

    @Test
    fun `an expired session needs reconnect before a run`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(needsReconnect = true))
    }

    @Test
    fun `the hour after a success is unavailable`() {
        assertEquals(SyncIndicatorState.UNAVAILABLE, state(coolingDown = true))
    }
}
