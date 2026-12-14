package eu.logophilia.embers

import android.app.Application
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class EmbersApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: EmbersDatabase by lazy { EmbersDatabase.build(this) }

    val repository: EmbersRepository by lazy { EmbersRepository(database) }

    val cookieStore: CookieStore by lazy { CookieStore(this) }

    private val kdpClient: KdpClient by lazy { KdpClient(cookieStore) }

    val syncEngine: SyncEngine by lazy {
        SyncEngine(repository, kdpClient, database.syncStateDao())
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            SeedData.importIfEmpty(this@EmbersApplication, repository)
        }
    }
}
