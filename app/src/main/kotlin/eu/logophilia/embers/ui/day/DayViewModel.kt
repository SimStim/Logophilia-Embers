package eu.logophilia.embers.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.DailyOverview
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.EmbersDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class DayUiState(
    val loading: Boolean = true,
    val overview: DailyOverview? = null,
)

class DayViewModel(
    private val repository: EmbersRepository,
    database: EmbersDatabase,
) : ViewModel() {

    /**
     * Recomputes the three-day window whenever either daily source changes:
     * workbook activity for counts and the one-day marketplace snapshots for
     * royalties. The window always ends today, so a delayed report leaves the
     * newest column at zero instead of moving the window backwards.
     */
    val state: StateFlow<DayUiState> = combine(
        database.activityDao().observeLastUpdate(),
        database.marketplaceEstimateDayDao().observeLastUpdate(),
    ) { _, _ -> Unit }
        .map {
            DayUiState(loading = false, overview = repository.dailyOverview())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DayUiState(),
        )

    companion object {
        fun factory(
            repository: EmbersRepository,
            database: EmbersDatabase,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DayViewModel(repository, database) as T
        }
    }
}
