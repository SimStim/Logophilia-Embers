package eu.logophilia.embers.ui.ever

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.AllTimeTotals
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.EmbersDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class EverUiState(
    val loading: Boolean = true,
    val totals: AllTimeTotals? = null,
)

class EverViewModel(
    private val repository: EmbersRepository,
    database: EmbersDatabase,
) : ViewModel() {

    /**
     * Recomputes the all-time totals whenever the daily activity or daily
     * marketplace snapshots change, so an import or finished sync refreshes
     * Ever without reopening the app.
     */
    val state: StateFlow<EverUiState> = combine(
        database.activityDao().observeLastUpdate(),
        database.marketplaceEstimateDayDao().observeLastUpdate(),
    ) { _, _ -> Unit }
        .map {
            EverUiState(loading = false, totals = repository.allTimeTotals())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = EverUiState(),
        )

    companion object {
        fun factory(
            repository: EmbersRepository,
            database: EmbersDatabase,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                EverViewModel(repository, database) as T
        }
    }
}
