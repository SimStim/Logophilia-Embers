package eu.logophilia.embers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.logophilia.embers.data.settings.ThemeMode
import eu.logophilia.embers.ui.EmbersApp
import eu.logophilia.embers.ui.theme.EmbersTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EmbersApplication
        setContent {
            val settings by app.settingsStore.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.theme) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            EmbersTheme(darkTheme = darkTheme) {
                EmbersApp(
                    repository = app.repository,
                    cookieStore = app.cookieStore,
                    syncEngine = app.syncEngine,
                    networkGate = app.networkGate,
                    database = app.database,
                    settingsStore = app.settingsStore,
                )
            }
        }
    }
}
