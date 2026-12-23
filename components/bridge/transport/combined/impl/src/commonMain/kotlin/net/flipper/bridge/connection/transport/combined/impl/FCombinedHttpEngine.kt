package net.flipper.bridge.connection.transport.combined.impl

import io.ktor.client.engine.DEFAULT_CAPABILITIES
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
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

private val LOCAL_CONNECTION_TIMEOUT = 15.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FCombinedHttpEngine(
    private val connectionPool: SharedConnectionPool,
    private val connections: StateFlow<List<AutoReconnectConnection>>,
    private val localConnectionFlow: Flow<Boolean>
) : HttpClientEngineBase("bb-combined-http"), LogTagProvider {
    override val TAG = "FCombinedHttpEngine"

    override val config = HttpClientEngineConfig()

    @InternalAPI
    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val requestedCapabilities = data.attributes.getOrNull(RequestCapabilityKey)
        if (requestedCapabilities.orEmpty().contains(FHTTPTransportCapability.BB_LOCAL_CONNECTION)) {
            awaitLocalConnection()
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
        check(currentDelegates.isNotEmpty()) { "No connected devices" }

        val filteredDelegates = if (requestedCapabilities.isNullOrEmpty()) {
            currentDelegates.toList()
        } else {
            currentDelegates.filter { it.second.containsAll(requestedCapabilities) }
                .also {
                    if (it.isEmpty()) {
                        error("No delegate with capabilities $requestedCapabilities. Existed: $currentDelegates")
                    }
                }
        }.map { it.first }

        return executeWithRetry(data, filteredDelegates)
    }

    private suspend fun awaitLocalConnection() {
        val hasBluetooth = connections.value.any { connection ->
            connection.config.hasType(FInternalTransportConnectionType.BLE)
        }
        if (!hasBluetooth) return

        val isConnected = withTimeoutOrNull(LOCAL_CONNECTION_TIMEOUT) {
            localConnectionFlow.first { isLocalConnection -> isLocalConnection }
        }
        check(isConnected == true) { "No local connection in $LOCAL_CONNECTION_TIMEOUT" }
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
        throw lastException ?: error("No delegates available")
    }

    // It should be as wide as possible
    override val supportedCapabilities: Set<HttpClientEngineCapability<*>>
        get() = DEFAULT_CAPABILITIES + WebSocketCapability + WebSocketExtensionsCapability
}
