package eu.logophilia.embers.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.DailyOverview
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.ui.components.TitleActivity
import eu.logophilia.embers.ui.components.toTitleActivities
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class DayUiState(
    val loading: Boolean = true,
    val overview: DailyOverview? = null,
    val titlesByDate: Map<LocalDate, List<TitleActivity>> = emptyMap(),
)

class DayViewModel(
    private val repository: EmbersRepository,
    database: EmbersDatabase,
) : ViewModel() {

    /**
     * Recomputes the three-day window whenever either daily source changes:
     * workbook activity for counts and the one-day marketplace snapshots for
     * royalties. Every day in the window gets its title list and BSR join so
     * the Day screen can switch the activity card without another query, and
     * the window always ends today so a delayed report leaves the newest
     * column at zero instead of moving the window backwards.
     */
    val state: StateFlow<DayUiState> = combine(
        database.activityDao().observeLastUpdate(),
        database.marketplaceEstimateDayDao().observeLastUpdate(),
        repository.observeBsr(),
    ) { _, _, bsr -> bsr.associateBy { it.asin } }
        .map { bsrByAsin ->
            val today = LocalDate.now()
            val overview = repository.dailyOverview(today)
            DayUiState(
                loading = false,
                overview = overview,
                titlesByDate = overview.days.associate { day ->
                    day.date to repository.dayTitleRows(day.date).toTitleActivities(bsrByAsin)
                },
            )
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
