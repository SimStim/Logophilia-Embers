package eu.logophilia.embers.ui.sync

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.db.SyncStateEntity
import eu.logophilia.embers.data.kdp.KdpException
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
    data class TooSoon(val eligibleAt: Long) : SyncMessage
    data class Failed(val error: KdpException?) : SyncMessage
}

class SyncViewModel(
    private val engine: SyncEngine,
    private val cookieStore: CookieStore,
    database: EmbersDatabase,
) : ViewModel() {

    val connected: StateFlow<Boolean> = cookieStore.connected

    val progress: StateFlow<SyncProgress?> = engine.progress

    val syncState: StateFlow<SyncStateEntity?> = database.syncStateDao()
        .observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<SyncMessage?>(null)
    val message: StateFlow<SyncMessage?> = _message.asStateFlow()

    private var syncJob: Job? = null

    init {
        if (cookieStore.hasSession()) sync()
    }

    fun saveSession(cookieHeader: String) {
        cookieStore.save(cookieHeader)
        sync()
    }

    fun sync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            _message.value = null
            try {
                when (val outcome = engine.sync()) {
                    is SyncOutcome.Success -> _message.value = SyncMessage.Complete(outcome.windows)
                    is SyncOutcome.TooSoon -> _message.value = SyncMessage.TooSoon(outcome.eligibleAt)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: KdpException) {
                if (error is KdpException.SessionExpired) clearSession()
                _message.value = SyncMessage.Failed(error)
            } catch (error: Exception) {
                _message.value = SyncMessage.Failed(null)
            }
        }
    }

    fun signOut() {
        syncJob?.cancel()
        syncJob = null
        clearSession()
        _message.value = null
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
            database: EmbersDatabase,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SyncViewModel(engine, cookieStore, database) as T
        }
    }
}
