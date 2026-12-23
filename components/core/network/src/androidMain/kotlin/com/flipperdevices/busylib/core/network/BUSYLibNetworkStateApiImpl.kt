package com.flipperdevices.busylib.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import net.flipper.busylib.core.wrapper.wrap
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info

class BUSYLibNetworkStateApiImpl(
    context: Context,
    scope: CoroutineScope
) : BUSYLibAndroidNetworkStateApi, ConnectivityManager.NetworkCallback(), LogTagProvider {
    override val TAG = "NetworkStateApi"
    private val lifecycleHolder = LifecyclesHolderFlow(
        listOf(
            LifecyclesHolderFlow.LifecycleWithState(
                lifecycle = ProcessLifecycleOwner.get().lifecycle,
                shouldBeState = Lifecycle.State.RESUMED
            )
        )
    )
    private val isInternetAvailableMutableFlow = MutableStateFlow(false)

    override val isInternetAvailableFlow = isInternetAvailableMutableFlow.wrap()

    override val isAppActiveFlow = lifecycleHolder.isAnyLifecycleOnStartFlow
        .stateIn(scope, SharingStarted.Eagerly, false)
        .wrap()

    override val isNetworkAvailableFlow = combine(
        isInternetAvailableMutableFlow,
        isAppActiveFlow
    ) { isNetworkAvailable, isAllLifecyclesOnStart ->
        info { "Is network available: $isNetworkAvailable, is all lifecycle on start: $isAllLifecyclesOnStart" }
        isNetworkAvailable && isAllLifecyclesOnStart
    }.stateIn(scope, SharingStarted.Eagerly, false).wrap()

    init {
        val connectivityManager =
            ContextCompat.getSystemService(context, ConnectivityManager::class.java)
        info { "Init with manager $connectivityManager" }
        connectivityManager?.registerDefaultNetworkCallback(this)
    }

    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        super.onCapabilitiesChanged(network, networkCapabilities)
        val isVpn = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val hasUnderlyingNetwork = UNDERLYING_TRANSPORTS.any(networkCapabilities::hasTransport)
        isInternetAvailableMutableFlow.value = !isVpn || hasUnderlyingNetwork
    }

    override fun onLost(network: Network) {
        info { "Network lost: $network" }
        super.onLost(network)
        isInternetAvailableMutableFlow.value = false
    }

    override fun addLifecycle(lifecycle: Lifecycle, expectedState: Lifecycle.State) {
        info { "Add lifecycle $lifecycle with shouldBeState $expectedState" }
        lifecycleHolder.addLifecycle(lifecycle, expectedState)
    }

    companion object {
        private val UNDERLYING_TRANSPORTS = listOf(
            NetworkCapabilities.TRANSPORT_WIFI,
            NetworkCapabilities.TRANSPORT_CELLULAR,
            NetworkCapabilities.TRANSPORT_ETHERNET,
            NetworkCapabilities.TRANSPORT_BLUETOOTH,
            NetworkCapabilities.TRANSPORT_USB,
            NetworkCapabilities.TRANSPORT_SATELLITE
        )
    }
}
