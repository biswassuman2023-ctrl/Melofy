package com.opentune.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** What Melofy needs to know about the connection. */
fun interface NetworkMonitor {
    /** Whether the connection in use right now has a data limit, as mobile data and some Wi-Fi do. */
    fun isMetered(): Boolean
}

/** Says each time there is a connection again. */
fun interface ConnectionReturns {
    fun watch(): Flow<Unit>
}

/** Android's own word for the connection in use; it also speaks once at the start, when there is one. */
class SystemConnectionReturns @Inject constructor(@ApplicationContext context: Context) : ConnectionReturns {
    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    override fun watch(): Flow<Unit> = callbackFlow {
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        connectivity?.registerDefaultNetworkCallback(listener)
        awaitClose { connectivity?.unregisterNetworkCallback(listener) }
    }
}

/** Asks Android at that moment (`ACCESS_NETWORK_STATE`); if it can't tell, data is spared. */
class SystemNetworkMonitor @Inject constructor(@ApplicationContext context: Context) : NetworkMonitor {
    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    override fun isMetered(): Boolean = connectivity?.isActiveNetworkMetered ?: true
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkMonitorModule {
    @Binds
    abstract fun bindNetworkMonitor(impl: SystemNetworkMonitor): NetworkMonitor

    @Binds
    abstract fun bindConnectionReturns(impl: SystemConnectionReturns): ConnectionReturns
}
