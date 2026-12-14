package eu.logophilia.embers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.logophilia.embers.ui.EmbersApp
import eu.logophilia.embers.ui.theme.EmbersTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EmbersApplication
        setContent {
            EmbersTheme {
                EmbersApp(
                    repository = app.repository,
                    cookieStore = app.cookieStore,
                    syncEngine = app.syncEngine,
                    networkGate = app.networkGate,
                    database = app.database,
                )
            }
        }
    }
}
