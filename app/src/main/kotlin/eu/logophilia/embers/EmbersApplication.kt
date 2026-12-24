package eu.logophilia.embers

import android.app.Application
import android.content.Intent
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import eu.logophilia.embers.data.EmbersRepository
import eu.logophilia.embers.data.auth.CookieCrypto
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.author.AuthorCentralClient
import eu.logophilia.embers.data.cover.CoverStore
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.demo.DemoDataLoader
import eu.logophilia.embers.data.kdp.KdpClient
import eu.logophilia.embers.data.kdp.ReportArchive
import eu.logophilia.embers.data.net.ConnectivityManagerGate
import eu.logophilia.embers.data.settings.SettingsStore
import eu.logophilia.embers.data.sync.SyncEngine
import eu.logophilia.embers.ui.components.clearCoverCache
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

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

    private val resetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Hidden reset entry point: waits for the current sync/archive replay to
     * finish, wipes every app-owned store, then opens a fresh MainActivity task
     * so all UI/ViewModel state starts from scratch.
     */
    fun requestFactoryReset(
        waitForIdle: suspend () -> Unit,
        onFailure: () -> Unit,
    ) {
        resetScope.launch {
            try {
                waitForIdle()
                clearAllAppData()
                startActivity(
                    Intent(this@EmbersApplication, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onFailure()
            }
        }
    }

    /**
     * Hidden demo-data entry point: waits for active local work, replaces the
     * local sales data with the bundled demonstration snapshot, rebuilds
     * summaries, fetches covers best-effort, then opens a fresh task.
     */
    fun requestDemoLoad(
        waitForIdle: suspend () -> Unit,
        onFailure: () -> Unit,
    ) {
        resetScope.launch {
            try {
                waitForIdle()
                DemoDataLoader.load(
                    context = this@EmbersApplication,
                    database = database,
                    repository = repository,
                    coverStore = coverStore,
                    networkGate = networkGate::isUnmetered,
                )
                startActivity(
                    Intent(this@EmbersApplication, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e("EmbersDemo", "Demo data load failed", error)
                onFailure()
            }
        }
    }

    private suspend fun clearAllAppData() {
        withContext(Dispatchers.IO) {
            database.clearAllTables()
            filesDir.listFiles()?.forEach { it.deleteRecursively() }
            cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
            settingsStore.reset()
            cookieStore.clear()
            CookieCrypto.deleteKey()
        }
        withContext(Dispatchers.Main.immediate) {
            val cookies = CookieManager.getInstance()
            suspendCancellableCoroutine { continuation ->
                cookies.removeAllCookies {
                    cookies.flush()
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            WebStorage.getInstance().deleteAllData()
        }
        clearCoverCache()
    }
}
