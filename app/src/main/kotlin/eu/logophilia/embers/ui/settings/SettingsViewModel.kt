package eu.logophilia.embers.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import eu.logophilia.embers.data.EmbersRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SettingsUiState(
    val connected: Boolean = false,
    val days: Int = 0,
    val titles: Int = 0,
    val oldestDay: String? = null,
    val newestDay: String? = null,
) {
    val hasData: Boolean get() = days > 0
}

class SettingsViewModel(private val repository: EmbersRepository) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val summary = repository.librarySummary()
            _state.value = SettingsUiState(
                connected = false,
                days = summary.days,
                titles = summary.titles,
                oldestDay = summary.oldestDay?.let(::formatDay),
                newestDay = summary.newestDay?.let(::formatDay),
            )
        }
    }

    private fun formatDay(raw: String): String? =
        runCatching {
            LocalDate.parse(raw).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
        }.getOrNull()

    companion object {
        fun factory(repository: EmbersRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SettingsViewModel(repository) as T
            }
    }
}
