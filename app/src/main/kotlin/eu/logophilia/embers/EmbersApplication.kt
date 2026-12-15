package eu.logophilia.embers

import android.app.Application
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.author.AuthorCentralClient
import eu.logophilia.embers.data.cover.CoverStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.kdp.ReportArchive
import eu.logophilia.embers.data.net.ConnectivityManagerGate
import eu.logophilia.embers.data.settings.SettingsStore
import eu.logophilia.embers.data.sync.SyncEngine
import java.io.File

class EmbersApplication : Application() {

    val database: EmbersDatabase by lazy { EmbersDatabase.build(this) }

    val repository: EmbersRepository by lazy { EmbersRepository(database) }

    val cookieStore: CookieStore by lazy { CookieStore(this) }

    val settingsStore: SettingsStore by lazy { SettingsStore(this) }

    val networkGate: ConnectivityManagerGate by lazy { ConnectivityManagerGate(this) }

    val coverStore: CoverStore by lazy {
        CoverStore(this, networkGate = networkGate::isUnmetered)
    }

    /** Verbatim copies of every Amazon file, used for rebuilds and local tests. */
    val reportArchive: ReportArchive by lazy {
        ReportArchive(File(filesDir, "kdp"))
    }

    private val kdpClient: KdpClient by lazy {
        KdpClient(cookieStore, networkGate::isUnmetered)
    }

    private val authorCentralClient: AuthorCentralClient by lazy {
        AuthorCentralClient(cookieStore)
    }

    val syncEngine: SyncEngine by lazy {
        SyncEngine(
            repository = repository,
            client = kdpClient,
            stateDao = database.syncStateDao(),
            coverStore = coverStore,
            authorClient = authorCentralClient,
            archive = reportArchive,
            networkGate = networkGate::isUnmetered,
        )
    }
}
