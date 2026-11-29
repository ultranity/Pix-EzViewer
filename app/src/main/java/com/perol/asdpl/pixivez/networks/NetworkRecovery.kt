package com.perol.asdpl.pixivez.networks

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

internal fun <T> isNetworkChange(
    previous: T?,
    available: T,
): Boolean = previous != available

object NetworkRecovery {
    private val mutableEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events = mutableEvents.asSharedFlow()

    fun register(
        context: Context,
        applicationScope: CoroutineScope,
    ) {
        val manager =
            context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
        var currentNetwork =
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> manager.activeNetwork
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP ->
                    manager.allNetworks
                        .firstOrNull { network ->
                            manager
                                .getNetworkCapabilities(network)
                                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                        }
                else -> null
            }
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!isNetworkChange(currentNetwork, network)) return
                    currentNetwork = network
                    applicationScope.launch {
                        if (NetworkConfig.current.sni == SniMode.ECH) {
                            EchApiTransport.configs.onNetworkAvailable()
                        }
                        mutableEvents.emit(Unit)
                    }
                }

                override fun onLost(network: Network) {
                    if (currentNetwork == network) currentNetwork = null
                }
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            manager.registerDefaultNetworkCallback(callback)
        } else {
            manager.registerNetworkCallback(
                NetworkRequest
                    .Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                callback,
            )
        }
    }
}
