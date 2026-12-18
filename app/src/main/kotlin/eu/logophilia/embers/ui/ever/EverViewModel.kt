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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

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
) : ViewModel() {

    private val _state = MutableStateFlow(EverUiState())
    val state: StateFlow<EverUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.snapshotVersion.collect { refresh() }
        }
    }

    /** One-shot load of the calculated Ever snapshot. */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val payload = repository.everSnapshot() ?: return@launch
            _state.value = EverUiState(
                loading = false,
                totals = payload.totals,
                titles = payload.titles,
                royaltyTitles = payload.royaltyTitles,
                kenpTitles = payload.kenpTitles,
                marketplaceRoyalties = payload.marketplaceRoyalties,
                royaltySplit = payload.royaltySplit,
            )
        }
    }

    companion object {
        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    EverViewModel(repository) as T
            }
    }
}
