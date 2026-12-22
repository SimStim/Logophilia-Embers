package eu.logophilia.embers.ui.sync

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.BuildConfig
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.auth.SessionTrace
import eu.logophilia.embers.data.auth.changedCookieNames
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.net.ConnectivityManagerGate
import eu.logophilia.embers.data.net.NetworkStatus
import eu.logophilia.embers.data.sync.SyncEngine
import eu.logophilia.embers.data.sync.SyncIncomplete
import eu.logophilia.embers.data.sync.SyncOutcome
import eu.logophilia.embers.data.sync.SyncProgress
import eu.logophilia.embers.data.sync.nextSyncAt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SyncMessage {
    data object Complete : SyncMessage
    data class Partial(val incomplete: Set<SyncIncomplete>) : SyncMessage
    data class Failed(val error: KdpException?) : SyncMessage
}

class SyncViewModel(
    private val engine: SyncEngine,
    private val cookieStore: CookieStore,
    private val networkGate: ConnectivityManagerGate,
    private val database: EmbersDatabase,
    private val repository: EmbersRepository,
) : ViewModel() {

    val connected: StateFlow<Boolean> = cookieStore.connected

    val networkStatus: StateFlow<NetworkStatus> = networkGate.statusFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = networkGate.status(),
        )

    val progress: StateFlow<SyncProgress?> = engine.progress

    private val _syncState = MutableStateFlow<SyncStateEntity?>(null)
    val syncState: StateFlow<SyncStateEntity?> = _syncState.asStateFlow()

    private val _message = MutableStateFlow<SyncMessage?>(null)
    val message: StateFlow<SyncMessage?> = _message.asStateFlow()

    /** True from the tap until the engine returns, including the few phases with no progress yet. */
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** One-shot request for the UI to refresh the session through the WebView. */
    private val _autoRefreshRequested = MutableStateFlow(false)
    val autoRefreshRequested: StateFlow<Boolean> = _autoRefreshRequested.asStateFlow()

    /**
     * Amazon asked for a fresh sign-in. The stored cookies are deliberately
     * kept: the WebView may still hold a trusted-device session, and clearing
     * it would force a password + OTP login. Persisted in [CookieStore] so a
     * process restart does not show a false "Connected".
     */
    val needsReconnect: StateFlow<Boolean> = cookieStore.needsReconnect

    private var syncJob: Job? = null
    private var archiveImportJob: Job? = null
    private var claimRefreshAttempted = false
    private var autoRefreshPending = false

    init {
        // Load the last sync state once for the Sync page without observing
        // sync_state live.
        viewModelScope.launch {
            try {
                _syncState.value = database.syncStateDao().get()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the initial null state.
            }
        }
        // Replay any archived estimates the database is missing even when the
        // account is logged out: this is local, and it is how a test install or
        // a rebuilt database is seeded. Nothing else runs on open: syncs only
        // start when the user asks for one.
        archiveImportJob = viewModelScope.launch {
            try {
                engine.importArchivedEstimates()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // An unreadable archive must not stop the screens from opening.
            }
            try {
                // Seed snapshots on first launch/migration, or rebuild if the
                // archive replay above wrote missing source data.
                repository.rebuildSnapshotsIfNeeded()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Views stay on the previous snapshot; the next hook retries.
            }
            try {
                _syncState.value = database.syncStateDao().get()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last loaded state.
            }
        }
    }

    /**
     * Waits for any in-flight archive replay or sync to finish before the
     * hidden reset clears the stores, without cancelling the run.
     */
    suspend fun awaitIdleForReset() {
        archiveImportJob?.join()
        syncJob?.join()
    }

    /**
     * Stores a captured session and immediately checks it with Amazon, even
     * when the sync cooldown would refuse a full run. The caller keeps the
     * login screen open while this runs and shows the result to the user.
     */
    suspend fun saveSession(cookieHeaders: Map<String, String>): KdpException? =
        withContext(Dispatchers.IO) {
            cookieStore.saveLogin(cookieHeaders)
            _message.value = null

            val error = try {
                engine.validateSession()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                KdpException.Http(0)
            }

            SessionTrace.log(
                "capture validation=${error?.javaClass?.simpleName ?: "ok"}",
            )
            when (error) {
                null -> cookieStore.markValidated()
                is KdpException.SessionExpired, is KdpException.ClaimRequired,
                is KdpException.NotConnected ->
                    cookieStore.markReconnectNeeded()
                // A signed-in account that KDP refuses is not a session expiry;
                // the sync screen explains it separately.
                else -> Unit
            }
            error
        }

    fun sync() {
        if (syncJob?.isActive == true || autoRefreshPending) return
        // The Sync screen shows why the button is disabled; nothing to report.
        if (!networkGate.isUnmetered()) return
        if (BuildConfig.DEBUG) traceWebViewJarDiff()
        claimRefreshAttempted = false
        launchSync()
    }

    /**
     * Called when the app starts or returns to the foreground. Only runs when
     * the opt-in setting is enabled, the session is connected, the link is
     * unmetered and the post-sync cooldown has elapsed.
     */
    fun autoSyncIfAllowed(enabled: Boolean) {
        if (!enabled) return
        if (syncJob?.isActive == true || autoRefreshPending) return
        if (!cookieStore.connected.value || cookieStore.needsReconnect.value) return
        if (!networkGate.isUnmetered()) return
        viewModelScope.launch {
            // Avoid racing the startup archive replay / snapshot seed.
            archiveImportJob?.join()
            if (syncJob?.isActive == true || autoRefreshPending) return@launch
            val state = try {
                database.syncStateDao().get()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            _syncState.value = state
            if (!shouldAutoSync(
                    enabled = enabled,
                    connected = cookieStore.connected.value,
                    needsReconnect = cookieStore.needsReconnect.value,
                    unmetered = networkGate.isUnmetered(),
                    nextSyncAt = nextSyncAt(state),
                    now = System.currentTimeMillis(),
                )
            ) {
                return@launch
            }
            if (BuildConfig.DEBUG) traceWebViewJarDiff()
            claimRefreshAttempted = false
            launchSync()
        }
    }

    /** Continues the interrupted manual sync after the automatic WebView refresh. */
    fun resumeAfterAutoRefresh() {
        autoRefreshPending = false
        if (syncJob?.isActive == true) return
        if (!networkGate.isUnmetered()) {
            _syncing.value = false
            return
        }
        launchSync()
    }

    /** The user closed the automatic refresh screen before it captured a session. */
    fun cancelAutoRefresh() {
        autoRefreshPending = false
        _autoRefreshRequested.value = false
        _syncing.value = false
        cookieStore.markReconnectNeeded()
        _message.value = SyncMessage.Failed(KdpException.SessionExpired)
    }

    fun consumeAutoRefreshRequest() {
        _autoRefreshRequested.value = false
    }

    private fun launchSync() {
        _syncing.value = true
        _message.value = null
        syncJob = viewModelScope.launch {
            var success: SyncOutcome.Success? = null
            try {
                when (val outcome = engine.sync()) {
                    is SyncOutcome.Success -> success = outcome
                    // The countdown on the Sync screen already explains the wait.
                    is SyncOutcome.TooSoon -> Unit
                    // The disabled button and its note explain the network gate.
                    is SyncOutcome.NotUnmetered -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: KdpException) {
                when (error) {
                    is KdpException.ClaimRequired -> {
                        if (!claimRefreshAttempted) {
                            // The WebView jar can complete the claim without a
                            // password; let the UI open it and auto-capture.
                            claimRefreshAttempted = true
                            autoRefreshPending = true
                            SessionTrace.log("claim hop detected; refreshing session in WebView")
                            _autoRefreshRequested.value = true
                        } else {
                            SessionTrace.log("claim hop survived refresh; asking to reconnect")
                            cookieStore.markReconnectNeeded()
                            _message.value = SyncMessage.Failed(KdpException.SessionExpired)
                        }
                    }
                    is KdpException.SessionExpired -> {
                        // Keep the cookie and the WebView jar. Reconnecting may
                        // need no password at all if Amazon still trusts the
                        // WebView's device cookies.
                        SessionTrace.log("session expired: keeping cookies, asking to reconnect")
                        cookieStore.markReconnectNeeded()
                        _message.value = SyncMessage.Failed(error)
                    }
                    else -> _message.value = SyncMessage.Failed(error)
                }
            } catch (error: Exception) {
                _message.value = SyncMessage.Failed(null)
            } finally {
                // Post-sync hook: run the view calculations once if this cycle
                // wrote any source data (even a partial cycle that later
                // failed). The flag is cleared only after the commit.
                try {
                    repository.rebuildSnapshotsIfNeeded()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the sync outcome; the flag stays set for a retry.
                }
                try {
                    _syncState.value = database.syncStateDao().get()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep the last loaded state.
                }
                success?.let { outcome ->
                    cookieStore.markValidated()
                    // The window count stays a diagnostic; the screen
                    // reports the outcome, not the number of requests.
                    SessionTrace.log("sync complete windows=${outcome.windows}")
                    _message.value = if (outcome.incomplete.isEmpty()) {
                        SyncMessage.Complete
                    } else {
                        SyncMessage.Partial(outcome.incomplete)
                    }
                }
                if (!autoRefreshPending) _syncing.value = false
            }
        }
    }

    fun signOut() {
        syncJob?.cancel()
        syncJob = null
        _autoRefreshRequested.value = false
        claimRefreshAttempted = false
        autoRefreshPending = false
        clearSession()
        _message.value = null
        _syncing.value = false
    }

    private fun clearSession() {
        cookieStore.clear()
        // removeAllCookies is asynchronous; flush only after it has completed.
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
        }
    }

    fun dismissMessage() {
        _message.value = null
    }

    /**
     * Debug-only comparison of the stored per-host headers with the WebView's
     * persistent cookie jar. Logs changed cookie names only, never values.
     */
    private fun traceWebViewJarDiff() {
        val manager = CookieManager.getInstance()
        for (host in CookieStore.LOGIN_HOSTS) {
            val jar = manager.getCookie("https://$host/")
            val stored = cookieStore.exactHeaderFor(host)
            SessionTrace.log(
                "jar diff host=$host changed=${changedCookieNames(stored, jar)}",
            )
        }
    }

    companion object {
        fun factory(
            engine: SyncEngine,
            cookieStore: CookieStore,
            networkGate: ConnectivityManagerGate,
            database: EmbersDatabase,
            repository: EmbersRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SyncViewModel(engine, cookieStore, networkGate, database, repository) as T
        }
    }
}
