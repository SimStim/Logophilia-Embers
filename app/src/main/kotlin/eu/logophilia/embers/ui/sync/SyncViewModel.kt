package eu.logophilia.embers.ui.sync

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.kdp.KdpException
import eu.logophilia.embers.data.net.ConnectivityManagerGate
import eu.logophilia.embers.data.net.NetworkStatus
import eu.logophilia.embers.data.sync.SyncEngine
import eu.logophilia.embers.data.sync.SyncOutcome
import eu.logophilia.embers.data.sync.SyncProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SyncMessage {
    data class Complete(val windows: Int) : SyncMessage
    data class Failed(val error: KdpException?) : SyncMessage
}

class SyncViewModel(
    private val engine: SyncEngine,
    private val cookieStore: CookieStore,
    private val networkGate: ConnectivityManagerGate,
    database: EmbersDatabase,
) : ViewModel() {

    val connected: StateFlow<Boolean> = cookieStore.connected

    val networkStatus: StateFlow<NetworkStatus> = networkGate.statusFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = networkGate.status(),
        )

    val progress: StateFlow<SyncProgress?> = engine.progress

    val syncState: StateFlow<SyncStateEntity?> = database.syncStateDao()
        .observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<SyncMessage?>(null)
    val message: StateFlow<SyncMessage?> = _message.asStateFlow()

    /** True from the tap until the engine returns, including the few phases with no progress yet. */
    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** A failed run stays grey in the top bar until the next attempt clears it. */
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private var syncJob: Job? = null

    init {
        // Replay any archived estimates the database is missing even when the
        // account is logged out: this is local, and it is how a test install or
        // a rebuilt database is seeded.
        viewModelScope.launch {
            try {
                engine.importArchivedEstimates()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // An unreadable archive must not stop the screens from opening.
            }
        }

        // The automatic sync on app open is a download too: skip it on a
        // metered or absent connection instead of letting the engine reject it.
        if (cookieStore.hasSession() && networkGate.isUnmetered()) sync()
    }

    fun saveSession(cookieHeader: String) {
        cookieStore.save(cookieHeader)
        sync()
    }

    fun sync() {
        if (syncJob?.isActive == true) return
        // The Sync screen shows why the button is disabled; nothing to report.
        if (!networkGate.isUnmetered()) return
        _syncing.value = true
        _failed.value = false
        _message.value = null
        syncJob = viewModelScope.launch {
            try {
                when (val outcome = engine.sync()) {
                    is SyncOutcome.Success -> _message.value = SyncMessage.Complete(outcome.windows)
                    // The countdown on the Sync screen already explains the wait.
                    is SyncOutcome.TooSoon -> Unit
                    // The disabled button and its note explain the network gate.
                    is SyncOutcome.NotUnmetered -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: KdpException) {
                if (error is KdpException.SessionExpired) clearSession()
                _failed.value = true
                _message.value = SyncMessage.Failed(error)
            } catch (error: Exception) {
                _failed.value = true
                _message.value = SyncMessage.Failed(null)
            } finally {
                _syncing.value = false
            }
        }
    }

    fun signOut() {
        syncJob?.cancel()
        syncJob = null
        clearSession()
        _message.value = null
        _syncing.value = false
        _failed.value = false
    }

    private fun clearSession() {
        cookieStore.clear()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    fun dismissMessage() {
        _message.value = null
    }

    companion object {
        fun factory(
            engine: SyncEngine,
            cookieStore: CookieStore,
            networkGate: ConnectivityManagerGate,
            database: EmbersDatabase,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SyncViewModel(engine, cookieStore, networkGate, database) as T
        }
    }
}
