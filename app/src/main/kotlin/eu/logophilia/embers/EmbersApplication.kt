package eu.logophilia.embers

import android.app.Application
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.db.EmbersDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class EmbersApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: EmbersDatabase by lazy { EmbersDatabase.build(this) }

    val repository: EmbersRepository by lazy { EmbersRepository(database) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            SeedData.importIfEmpty(this@EmbersApplication, repository)
        }
    }
}
