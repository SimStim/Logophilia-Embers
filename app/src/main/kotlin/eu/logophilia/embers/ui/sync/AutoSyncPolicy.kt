package eu.logophilia.embers.ui.sync

/**
 * Whether a foreground app start/resume may start a sync automatically.
 * The setting is opt-in; a run is allowed only with a connected, validated
 * session on an unmetered network and outside the post-sync cooldown.
 */
internal fun shouldAutoSync(
    enabled: Boolean,
    connected: Boolean,
    needsReconnect: Boolean,
    unmetered: Boolean,
    nextSyncAt: Long?,
    now: Long,
): Boolean =
    enabled &&
        connected &&
        !needsReconnect &&
        unmetered &&
        (nextSyncAt == null || now >= nextSyncAt)
