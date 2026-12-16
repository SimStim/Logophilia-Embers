package eu.logophilia.embers.data.sync

import eu.logophilia.embers.data.db.SyncStateEntity

/**
 * The moment the next full run becomes eligible, or null when no run has
 * finished or the first backfill is still incomplete.
 *
 * A successful run arms the cooldown as its last action: [SyncStateEntity.lastSyncAt]
 * is the finish time, and the wait is the full minimum interval from there. The
 * run's own duration is recorded in [SyncStateEntity.lastSyncDurationMs] for
 * diagnostics, but it does not shorten the wait, so the countdown starts at the
 * full interval when the run ends.
 */
internal fun nextSyncAt(state: SyncStateEntity?): Long? {
    if (state == null || !state.backfillComplete) return null
    val last = state.lastSyncAt ?: return null
    return last + SyncEngine.MIN_INTERVAL_MS
}
