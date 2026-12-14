package eu.logophilia.embers.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class NetworkStatus {
    UNMETERED,
    METERED,
    OFFLINE,
}

/**
 * Sync is only allowed over a validated, unmetered network so a report download
 * never spends the user's mobile data. Mirrors Hermes' gate: the active network
 * must be validated and either not metered or — API 30+ — temporarily not
 * metered. A hotspot fed by someone else's mobile data still reports unmetered;
 * no finer client-side signal exists.
 */
class ConnectivityManagerGate(context: Context) {

    private val connectivity =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    fun status(): NetworkStatus {
        val network = connectivity?.activeNetwork ?: return NetworkStatus.OFFLINE
        val capabilities = connectivity.getNetworkCapabilities(network)
            ?: return NetworkStatus.OFFLINE
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            return NetworkStatus.OFFLINE
        }
        val unmetered =
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
                (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                        capabilities.hasCapability(
                            NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED,
                        )
                    )
        return if (unmetered) NetworkStatus.UNMETERED else NetworkStatus.METERED
    }

    fun isUnmetered(): Boolean = status() == NetworkStatus.UNMETERED

    /**
     * Emits the current status and then once per network change, so the Sync
     * screen can enable or disable its button without a manual refresh.
     */
    fun statusFlow(): Flow<NetworkStatus> = callbackFlow {
        trySend(status())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(status())
            }

            override fun onLost(network: Network) {
                trySend(status())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                trySend(status())
            }
        }
        connectivity?.registerDefaultNetworkCallback(callback)
        awaitClose {
            runCatching { connectivity?.unregisterNetworkCallback(callback) }
        }
    }
}
