package com.opentune.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** What Melofy needs to know about the connection. */
fun interface NetworkMonitor {
    /** Whether the connection in use right now has a data limit, as mobile data and some Wi-Fi do. */
    fun isMetered(): Boolean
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
}
