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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.flipper.busylib.core.wrapper.wrap
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info

class BUSYLibNetworkStateApiImpl(
    context: Context,
    scope: CoroutineScope
) : BUSYLibAndroidNetworkStateApi, ConnectivityManager.NetworkCallback(), LogTagProvider {
    override val TAG = "NetworkStateApi"
    private val connectivityManager = ContextCompat.getSystemService(context, ConnectivityManager::class.java)
    private val lifecycleHolder = LifecyclesHolderFlow(
        listOf(
            LifecyclesHolderFlow.LifecycleWithState(
                lifecycle = ProcessLifecycleOwner.get().lifecycle,
                shouldBeState = Lifecycle.State.RESUMED
            )
        )
    )
    private val defaultNetworkCapabilitiesFlow = MutableStateFlow(
        connectivityManager?.run { getNetworkCapabilities(activeNetwork) }
    )

    override val isInternetAvailableFlow = defaultNetworkCapabilitiesFlow
        .map { capabilities -> capabilities.hasInternet() }
        .stateIn(scope, SharingStarted.Eagerly, defaultNetworkCapabilitiesFlow.value.hasInternet())
        .wrap()

    override val isNetworkAvailableFlow = combine(
        defaultNetworkCapabilitiesFlow.map { capabilities -> capabilities.hasUnderlyingNetwork() },
        lifecycleHolder.isAnyLifecycleOnStartFlow
    ) { isNetworkAvailable, isAllLifecyclesOnStart ->
        info { "Is network available: $isNetworkAvailable, is all lifecycle on start: $isAllLifecyclesOnStart" }
        isNetworkAvailable && isAllLifecyclesOnStart
    }.stateIn(scope, SharingStarted.Eagerly, false).wrap()

    init {
        info { "Init with manager $connectivityManager" }
        connectivityManager?.registerDefaultNetworkCallback(this)
    }

    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
        super.onCapabilitiesChanged(network, networkCapabilities)
        defaultNetworkCapabilitiesFlow.value = networkCapabilities
    }

    override fun onLost(network: Network) {
        info { "Network lost: $network" }
        super.onLost(network)
        defaultNetworkCapabilitiesFlow.value = null
    }

    override fun addLifecycle(lifecycle: Lifecycle, expectedState: Lifecycle.State) {
        info { "Add lifecycle $lifecycle with shouldBeState $expectedState" }
        lifecycleHolder.addLifecycle(lifecycle, expectedState)
    }

    private fun NetworkCapabilities?.hasInternet(): Boolean {
        return hasUnderlyingNetwork() && this?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    // An always-on VPN stays the default network when the phone has no connection at all
    private fun NetworkCapabilities?.hasUnderlyingNetwork(): Boolean {
        if (this == null) return false
        return !hasTransport(NetworkCapabilities.TRANSPORT_VPN) || UNDERLYING_TRANSPORTS.any(::hasTransport)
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
