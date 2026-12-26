package net.flipper.bridge.connection.transport.combined.impl

import io.ktor.client.engine.DEFAULT_CAPABILITIES
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.websocket.WebSocketCapability
import io.ktor.client.plugins.websocket.WebSocketExtensionsCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import net.flipper.bridge.connection.transport.combined.impl.connections.AutoReconnectConnection
import net.flipper.bridge.connection.transport.combined.impl.connections.SharedConnectionPool
import net.flipper.bridge.connection.transport.combined.impl.utils.hasType
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionType
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPDeviceApi
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPTransportCapability
import net.flipper.bridge.connection.transport.common.api.serial.attributes.RequestCapabilityKey
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.error
import net.flipper.core.busylib.log.verbose
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FCombinedHttpEngine(
    private val connectionPool: SharedConnectionPool,
    private val connections: StateFlow<List<AutoReconnectConnection>>,
    private val directConnectionFlow: Flow<Boolean>
) : HttpClientEngineBase("bb-combined-http"), LogTagProvider {
    override val TAG = "FCombinedHttpEngine"

    override val config = HttpClientEngineConfig()

    @InternalAPI
    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val requestedCapabilities = data.attributes.getOrNull(RequestCapabilityKey)
        if (requestedCapabilities.orEmpty().contains(FHTTPTransportCapability.BB_DIRECT_CONNECTION)) {
            awaitDirectConnection()
        }

        val currentDelegates = connectionPool.get().first().map { snapshot ->
            if (snapshot.status !is FInternalTransportConnectionStatus.Connected) {
                return@map null
            }
            val deviceApi = snapshot.status.deviceApi
            if (deviceApi !is FHTTPDeviceApi) {
                return@map null
            }
            if (snapshot.capabilities == null) {
                return@map null
            }
            deviceApi to snapshot.capabilities
        }.filterNotNull()
        if (currentDelegates.isEmpty()) throw IOException("No connected devices")

        val filteredDelegates = if (requestedCapabilities.isNullOrEmpty()) {
            currentDelegates.toList()
        } else {
            currentDelegates.filter { it.second.containsAll(requestedCapabilities) }
                .also {
                    if (it.isEmpty()) {
                        throw IOException(
                            "No delegate with capabilities $requestedCapabilities. Existed: $currentDelegates"
                        )
                    }
                }
        }.map { it.first }

        return executeWithRetry(data, filteredDelegates)
    }

    /**
     * Bluetooth stays off while the cloud works, so a request that cannot go through the cloud turns it on and waits.
     *
     * @throws ConnectTimeoutException the only way for a Ktor engine to fail a request;
     * unlike other exceptions, it is not retried, so the wait does not repeat
     */
    private suspend fun awaitDirectConnection() {
        val hasBluetooth = connections.value.any { connection ->
            connection.config.hasType(FInternalTransportConnectionType.BLE)
        }
        if (!hasBluetooth) return

        val isConnected = withTimeoutOrNull(DIRECT_CONNECTION_TIMEOUT) {
            directConnectionFlow.first { isDirectConnection -> isDirectConnection }
        }
        if (isConnected == null) {
            throw ConnectTimeoutException("No Bluetooth or LAN connection in $DIRECT_CONNECTION_TIMEOUT")
        }
    }

    @InternalAPI
    private suspend fun executeWithRetry(
        data: HttpRequestData,
        filteredDelegates: List<FHTTPDeviceApi>
    ): HttpResponseData {
        var lastException: Throwable? = null
        for (delegate in filteredDelegates) {
            runSuspendCatching {
                verbose { "Dispatch request ${data.url} to $delegate" }
                delegate.getDeviceHttpEngine().execute(data)
            }.onSuccess {
                return it
            }.onFailure {
                error(it) { "Delegate $delegate failed, trying next" }
                lastException = it
            }
        }
        throw lastException ?: IOException("No delegates available")
    }

    // It should be as wide as possible
    override val supportedCapabilities: Set<HttpClientEngineCapability<*>>
        get() = DEFAULT_CAPABILITIES + WebSocketCapability + WebSocketExtensionsCapability

    companion object {
        private val DIRECT_CONNECTION_TIMEOUT = 15.seconds
    }
}
