package com.digestapi.capture.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class Connection { NONE, WIFI, OTHER }

/** Solo para explicar por qué algo sigue en espera. Cuándo se envía lo decide Android. */
fun connectionOf(context: Context): Flow<Connection> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) Connection.WIFI else Connection.OTHER)
        }

        override fun onLost(network: Network) {
            trySend(Connection.NONE)
        }
    }
    if (manager.activeNetwork == null) trySend(Connection.NONE)
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()
