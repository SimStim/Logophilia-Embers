package eu.logophilia.embers.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.ui.log.LogScreen
import eu.logophilia.embers.ui.log.LogViewModel
import eu.logophilia.embers.ui.settings.SettingsScreen
import eu.logophilia.embers.ui.settings.SettingsViewModel

@Composable
fun EmbersApp(repository: EmbersRepository) {
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val logViewModel: LogViewModel = viewModel(factory = LogViewModel.factory(repository))
    val logState by logViewModel.state.collectAsStateWithLifecycle()

    if (showSettings) {
        val settingsViewModel: SettingsViewModel =
            viewModel(factory = SettingsViewModel.factory(repository))
        val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()
        SettingsScreen(state = settingsState, onBack = { showSettings = false })
    } else {
        LogScreen(state = logState, onOpenSettings = { showSettings = true })
    }
}
