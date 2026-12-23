package net.flipper.bridge.connection.transport.combined.impl.connections

import com.flipperdevices.core.network.BUSYLibAppActivityApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionType
import net.flipper.core.busylib.ktx.common.combine

class BleConnectionGate(
    private val appActivityApi: BUSYLibAppActivityApi
) {
    private val connectionsFlow = MutableStateFlow<List<AutoReconnectConnection>?>(null)
    private val localRequestCountFlow = MutableStateFlow(0)

    private val isBleAllowedFlow = connectionsFlow
        .filterNotNull()
        .flatMapLatest(::getIsBleAllowedFlow)
        .distinctUntilChanged()

    fun setConnections(connections: List<AutoReconnectConnection>) {
        connectionsFlow.update { connections }
    }

    fun getIsAllowedFlow(config: FDeviceConnectionConfig<*>): Flow<Boolean> {
        return if (config.hasType(FInternalTransportConnectionType.BLE)) {
            isBleAllowedFlow
        } else {
            flowOf(true)
        }
    }

    suspend fun <T> withBleAllowed(block: suspend () -> T): T {
        localRequestCountFlow.update { count -> count + 1 }
        return try {
            block()
        } finally {
            localRequestCountFlow.update { count -> count - 1 }
        }
    }

    private fun getIsBleAllowedFlow(connections: List<AutoReconnectConnection>): Flow<Boolean> {
        val preferredConnections = connections.filterNot { connection ->
            connection.config.hasType(FInternalTransportConnectionType.BLE)
        }
        val hasCloud = preferredConnections.any { connection ->
            connection.config.hasType(FInternalTransportConnectionType.CLOUD)
        }
        if (!hasCloud) return flowOf(true)

        return combine(
            appActivityApi.isAppActiveFlow,
            appActivityApi.isInternetAvailableFlow,
            localRequestCountFlow,
            preferredConnections.map(AutoReconnectConnection::stateFlow).combine()
        ) { isAppActive, isInternetAvailable, localRequestCount, preferredStatuses ->
            val isPreferredConnected = preferredStatuses.any { status ->
                status is FInternalTransportConnectionStatus.Connected
            }
            val isCloudExpected = !isAppActive && isInternetAvailable
            localRequestCount > 0 || (!isPreferredConnected && !isCloudExpected)
        }
    }
}

private fun FDeviceConnectionConfig<*>.hasType(type: FInternalTransportConnectionType): Boolean {
    return getTransportTypes().contains(type)
}
