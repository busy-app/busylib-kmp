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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import net.flipper.bridge.connection.transport.combined.impl.connections.BleConnectionGate
import net.flipper.bridge.connection.transport.combined.impl.connections.ConnectionSnapshot
import net.flipper.bridge.connection.transport.combined.impl.connections.SharedConnectionPool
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
    private val bleConnectionGate: BleConnectionGate? = null
) : HttpClientEngineBase("bb-combined-http"), LogTagProvider {
    override val TAG = "FCombinedHttpEngine"

    override val config = HttpClientEngineConfig()

    @InternalAPI
    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val requestedCapabilities = data.attributes.getOrNull(RequestCapabilityKey)
        val isLocalRequest = requestedCapabilities?.singleOrNull() == FHTTPTransportCapability.BB_LOCAL_CONNECTION
        if (bleConnectionGate == null || !isLocalRequest) {
            return executeOnDelegates(data, requestedCapabilities)
        }
        return bleConnectionGate.withBleAllowed {
            withTimeoutOrNull(LOCAL_CONNECTION_TIMEOUT) {
                connectionPool.get().first { snapshots -> snapshots.any(::isLocalConnected) }
            }
            executeOnDelegates(data, requestedCapabilities)
        }
    }

    private fun isLocalConnected(snapshot: ConnectionSnapshot): Boolean {
        return snapshot.status is FInternalTransportConnectionStatus.Connected &&
            snapshot.capabilities.orEmpty().contains(FHTTPTransportCapability.BB_LOCAL_CONNECTION)
    }

    @InternalAPI
    private suspend fun executeOnDelegates(
        data: HttpRequestData,
        requestedCapabilities: Set<FHTTPTransportCapability>?
    ): HttpResponseData {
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
            HttpDelegate(
                deviceApi = deviceApi,
                capabilities = snapshot.capabilities,
                isBle = snapshot.status.connectionTypes.contains(FInternalTransportConnectionType.BLE)
            )
        }.filterNotNull()
        check(currentDelegates.isNotEmpty()) { "No connected devices" }

        val filteredDelegates = if (requestedCapabilities.isNullOrEmpty()) {
            currentDelegates.toList()
        } else {
            currentDelegates.filter { it.capabilities.containsAll(requestedCapabilities) }
                .also {
                    if (it.isEmpty()) {
                        error("No delegate with capabilities $requestedCapabilities. Existed: $currentDelegates")
                    }
                }
        }

        return executeWithRetry(data, filteredDelegates)
    }

    @InternalAPI
    private suspend fun executeWithRetry(
        data: HttpRequestData,
        filteredDelegates: List<HttpDelegate>
    ): HttpResponseData {
        var lastException: Throwable? = null
        for (delegate in filteredDelegates) {
            runSuspendCatching {
                verbose { "Dispatch request ${data.url} to $delegate" }
                executeOnDelegate(data, delegate)
            }.onSuccess {
                return it
            }.onFailure {
                error(it) { "Delegate $delegate failed, trying next" }
                lastException = it
            }
        }
        throw lastException ?: error("No delegates available")
    }

    @InternalAPI
    private suspend fun executeOnDelegate(
        data: HttpRequestData,
        delegate: HttpDelegate
    ): HttpResponseData {
        val httpEngine = delegate.deviceApi.getDeviceHttpEngine()
        return if (bleConnectionGate != null && delegate.isBle) {
            bleConnectionGate.withBleAllowed { httpEngine.execute(data) }
        } else {
            httpEngine.execute(data)
        }
    }

    // It should be as wide as possible
    override val supportedCapabilities: Set<HttpClientEngineCapability<*>>
        get() = DEFAULT_CAPABILITIES + WebSocketCapability + WebSocketExtensionsCapability

    private data class HttpDelegate(
        val deviceApi: FHTTPDeviceApi,
        val capabilities: List<FHTTPTransportCapability>,
        val isBle: Boolean
    )
}
