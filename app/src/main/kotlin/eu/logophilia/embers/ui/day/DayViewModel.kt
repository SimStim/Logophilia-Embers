package eu.logophilia.embers.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.DailyOverview
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.ui.components.TitleActivity
import eu.logophilia.embers.ui.components.toTitleActivities
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class DayUiState(
    val loading: Boolean = true,
    val overview: DailyOverview? = null,
    val titlesByDate: Map<LocalDate, List<TitleActivity>> = emptyMap(),
)

class DayViewModel(
    private val repository: EmbersRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DayUiState())
    val state: StateFlow<DayUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.snapshotVersion.collect { refresh() }
        }
    }

    /**
     * One-shot read of the three-day window around the system's today. Day has
     * no persistent sums to snapshot; it fetches the daily values and title
     * rows once on trigger/resume instead of observing the source tables live.
     */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val today = LocalDate.now()
            val overview = repository.dailyOverview(today)
            val bsrByAsin = repository.bsrMap()
            val titlesByDate = overview.days.associate { day ->
                day.date to repository.dayTitleRows(day.date).toTitleActivities(bsrByAsin)
            }
            _state.value = DayUiState(
                loading = false,
                overview = overview,
                titlesByDate = titlesByDate,
            )
        }
    }

    companion object {
        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    DayViewModel(repository) as T
            }
    }
}
