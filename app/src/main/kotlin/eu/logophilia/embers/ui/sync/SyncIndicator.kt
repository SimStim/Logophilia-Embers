package eu.logophilia.embers.ui.sync

/**
 * What the top-bar sync control shows, and what a tap does. [AVAILABLE] mirrors
 * an enabled "Sync now" on the Sync page: connected, no reconnect prompt, online
 * over an unmetered link, outside the one-hour wait, and with no run in flight.
 * Every tap opens the Sync page; active ink also starts the run.
 */
enum class SyncIndicatorState {
    /** Grey. No sync can start, so the tap only opens the Sync page. */
    UNAVAILABLE,

    /** Active ink. The tap opens the Sync page and starts a sync. */
    AVAILABLE,

    /** Active ink, rotating. The tap opens the Sync page to show the progress. */
    SYNCING,
}

internal fun syncIndicatorState(
    connected: Boolean,
    needsReconnect: Boolean,
    syncing: Boolean,
    hasProgress: Boolean,
    coolingDown: Boolean,
    unmetered: Boolean,
): SyncIndicatorState = when {
    syncing -> SyncIndicatorState.SYNCING
    connected && !needsReconnect && !hasProgress && !coolingDown && unmetered ->
        SyncIndicatorState.AVAILABLE

    else -> SyncIndicatorState.UNAVAILABLE
}
