package io.github.surang.mentorloop.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Connectivity boundary used to show the offline banner and classify offline failures.
 */
interface NetworkMonitor {
    val isOnline: Flow<Boolean>
}

class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val connectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override val isOnline: Flow<Boolean> = callbackFlow {
        fun currentlyOnline(): Boolean {
            val manager = connectivityManager ?: return false
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                trySend(currentlyOnline())
            }

            override fun onLost(network: android.net.Network) {
                // activeNetwork may still briefly point at the lost network inside this callback,
                // so report offline directly; a handover's onAvailable restores online state.
                trySend(false)
            }

            override fun onCapabilitiesChanged(
                network: android.net.Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                trySend(currentlyOnline())
            }

            override fun onUnavailable() {
                trySend(false)
            }
        }

        trySend(currentlyOnline())
        val registered = runCatching {
            connectivityManager?.registerDefaultNetworkCallback(callback)
        }.isSuccess
        awaitClose {
            if (registered) {
                runCatching { connectivityManager?.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()
}

class FakeNetworkMonitor(initialOnline: Boolean = true) : NetworkMonitor {
    val online = MutableStateFlow(initialOnline)

    override val isOnline: Flow<Boolean> = online
}
