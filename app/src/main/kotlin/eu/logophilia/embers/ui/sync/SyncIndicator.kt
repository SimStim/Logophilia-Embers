package eu.logophilia.embers.ui.sync

/**
 * What the top-bar sync control shows, and what a tap does. [AVAILABLE] mirrors
 * an enabled "Sync now" on the Sync page: connected, online over an unmetered
 * link, outside the one-hour wait, and with no run in flight.
 */
enum class SyncIndicatorState {
    /** Grey. No sync can start, so a tap opens the Sync page instead. */
    UNAVAILABLE,

    /** Active ink. A tap starts a sync. */
    AVAILABLE,

    /** Active ink, rotating. A tap opens the Sync page to show the progress. */
    SYNCING,
}

internal fun syncIndicatorState(
    connected: Boolean,
    syncing: Boolean,
    hasProgress: Boolean,
    coolingDown: Boolean,
    unmetered: Boolean,
    failed: Boolean,
): SyncIndicatorState = when {
    syncing -> SyncIndicatorState.SYNCING
    connected && !hasProgress && !coolingDown && unmetered && !failed ->
        SyncIndicatorState.AVAILABLE

    else -> SyncIndicatorState.UNAVAILABLE
}
