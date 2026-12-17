package eu.logophilia.embers.ui.ever

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.AllTimeTotals
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.EverKenpTitle
import eu.logophilia.embers.data.EverRoyaltyTitle
import eu.logophilia.embers.data.EverTitle
import eu.logophilia.embers.data.MarketplaceRoyalty
import eu.logophilia.embers.data.RoyaltySplit
import eu.logophilia.embers.data.db.EmbersDatabase
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class EverUiState(
    val loading: Boolean = true,
    val totals: AllTimeTotals? = null,
    val titles: List<EverTitle> = emptyList(),
    val royaltyTitles: List<EverRoyaltyTitle> = emptyList(),
    val kenpTitles: List<EverKenpTitle> = emptyList(),
    val marketplaceRoyalties: List<MarketplaceRoyalty> = emptyList(),
    val royaltySplit: RoyaltySplit = RoyaltySplit(0.0, 0.0),
)

class EverViewModel(
    private val repository: EmbersRepository,
    database: EmbersDatabase,
) : ViewModel() {

    /**
     * Recomputes the all-time totals and BSR-ranked titles whenever the daily
     * activity, daily marketplace snapshots or Sales Rank table change, so an
     * import or finished sync refreshes Ever without reopening the app.
     */
    val state: StateFlow<EverUiState> = combine(
        database.activityDao().observeLastUpdate(),
        database.marketplaceEstimateDayDao().observeLastUpdate(),
        database.titleBsrDao().observeAll(),
        database.titleEstimateDayDao().observeLastUpdate(),
        database.titleMarketplaceEstimateDao().observeLastUpdate(),
    ) { _, _, _, _, _ -> Unit }
        .map {
            EverUiState(
                loading = false,
                totals = repository.allTimeTotals(),
                titles = repository.everTitles(),
                royaltyTitles = repository.everRoyaltyTitles(),
                kenpTitles = repository.everKenpTitles(),
                marketplaceRoyalties = repository.allTimeMarketplaceRoyalties(),
                royaltySplit = repository.allTimeRoyaltySplit(),
            )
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
