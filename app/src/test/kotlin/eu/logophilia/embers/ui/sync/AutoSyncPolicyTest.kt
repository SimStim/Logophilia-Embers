package eu.logophilia.embers.ui.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSyncPolicyTest {

    private val now = 1_000_000L

    @Test
    fun `disabled auto sync never starts`() {
        assertFalse(
            shouldAutoSync(
                enabled = false,
                connected = true,
                needsReconnect = false,
                unmetered = true,
                nextSyncAt = null,
                now = now,
            ),
        )
    }

    @Test
    fun `auto sync needs a connected session and an unmetered network`() {
        assertFalse(allowed(connected = false))
        assertFalse(allowed(needsReconnect = true))
        assertFalse(allowed(unmetered = false))
        assertTrue(allowed())
    }

    @Test
    fun `auto sync waits for the cooldown`() {
        assertFalse(allowed(nextSyncAt = now + 1))
        assertTrue(allowed(nextSyncAt = now))
        assertTrue(allowed(nextSyncAt = now - 1))
    }

    private fun allowed(
        connected: Boolean = true,
        needsReconnect: Boolean = false,
        unmetered: Boolean = true,
        nextSyncAt: Long? = null,
    ): Boolean = shouldAutoSync(
        enabled = true,
        connected = connected,
        needsReconnect = needsReconnect,
        unmetered = unmetered,
        nextSyncAt = nextSyncAt,
        now = now,
    )
}
