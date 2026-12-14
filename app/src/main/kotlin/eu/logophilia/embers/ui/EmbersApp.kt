package eu.logophilia.embers.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.sync.SyncEngine
import eu.logophilia.embers.ui.login.LoginScreen
import eu.logophilia.embers.ui.log.LogScreen
import eu.logophilia.embers.ui.log.LogViewModel
import eu.logophilia.embers.ui.settings.SettingsScreen
import eu.logophilia.embers.ui.settings.SettingsViewModel
import eu.logophilia.embers.ui.sync.SyncViewModel

@Composable
fun EmbersApp(
    repository: EmbersRepository,
    cookieStore: CookieStore,
    syncEngine: SyncEngine,
    database: EmbersDatabase,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showLogin by rememberSaveable { mutableStateOf(false) }

    val appContext = LocalContext.current.applicationContext

    val logViewModel: LogViewModel = viewModel(
        factory = LogViewModel.factory(repository, appContext),
    )
    val logState by logViewModel.state.collectAsStateWithLifecycle()

    val syncViewModel: SyncViewModel = viewModel(
        factory = SyncViewModel.factory(syncEngine, cookieStore, database),
    )
    val connected by syncViewModel.connected.collectAsStateWithLifecycle()
    val progress by syncViewModel.progress.collectAsStateWithLifecycle()
    val message by syncViewModel.message.collectAsStateWithLifecycle()
    val syncState by syncViewModel.syncState.collectAsStateWithLifecycle()

    when {
        showLogin -> LoginScreen(
            onCaptured = { cookie ->
                showLogin = false
                syncViewModel.saveSession(cookie)
            },
            onClose = { showLogin = false },
        )

        showSettings -> {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(repository, cookieStore, database, appContext),
            )
            val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()

            SettingsScreen(
                state = settingsState,
                progress = progress,
                message = message,
                lastSyncAt = syncState?.lastSyncAt,
                onConnect = { showLogin = true },
                onSync = syncViewModel::sync,
                onSignOut = syncViewModel::signOut,
                onBack = { showSettings = false },
            )
        }

        else -> LogScreen(
            state = logState,
            syncing = progress != null,
            connected = connected,
            onOpenSettings = { showSettings = true },
            onConnect = { showLogin = true },
            onSync = syncViewModel::sync,
            onSelectMonth = logViewModel::selectMonth,
        )
    }
}
