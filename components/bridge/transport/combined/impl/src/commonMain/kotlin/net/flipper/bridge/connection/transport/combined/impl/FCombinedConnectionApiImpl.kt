package net.flipper.bridge.connection.transport.combined.impl

import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.combined.FCombinedConnectionApi
import net.flipper.bridge.connection.transport.combined.FCombinedConnectionConfig
import net.flipper.bridge.connection.transport.combined.impl.connections.AutoReconnectConnection
import net.flipper.bridge.connection.transport.combined.impl.connections.BleConnectionGate
import net.flipper.bridge.connection.transport.combined.impl.connections.ConnectionSnapshot
import net.flipper.bridge.connection.transport.combined.impl.connections.SharedConnectionPool
import net.flipper.bridge.connection.transport.combined.impl.metakey.CombinedMetaInfoApiImpl
import net.flipper.bridge.connection.transport.combined.impl.streaming.FCombinedStreamingApiImpl
import net.flipper.bridge.connection.transport.combined.impl.utils.UpdateConfigDelegate
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalDisconnectedReason
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.bridge.connection.transport.common.api.FTransportConnectionStatusListener
import net.flipper.bridge.connection.transport.common.api.meta.TransportMetaInfoData
import net.flipper.bridge.connection.transport.common.api.meta.TransportMetaInfoKey
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPTransportCapability
import net.flipper.bridge.connection.transport.common.api.serial.FStatusStreamingApi
import net.flipper.bridge.connection.transport.common.api.serial.StatusStreamingEvent
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.ktx.common.withLockResult
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info

@OptIn(ExperimentalCoroutinesApi::class)
class FCombinedConnectionApiImpl(
    private var currentConfig: FCombinedConnectionConfig,
    initialConnections: List<AutoReconnectConnection>,
    private val listener: FTransportConnectionStatusListener,
    private val connectionBuilder: FDeviceConfigToConnection,
    private val scope: CoroutineScope,
    private val bleConnectionGate: BleConnectionGate? = null
) : FCombinedConnectionApi, LogTagProvider, FStatusStreamingApi {
    override val TAG = "FCombinedConnectionApi"

    // Visible for testing
    val connections: StateFlow<List<AutoReconnectConnection>>
        field = MutableStateFlow(initialConnections)
    private val connectionPool = SharedConnectionPool(
        scope = scope,
        connectionsFlow = connections
    )

    private val updateMutex = Mutex()

    private val httpEngine = FCombinedHttpEngine(connectionPool, bleConnectionGate)
    private val metaInfoApi = CombinedMetaInfoApiImpl(connectionPool)
    private val streamingApi = FCombinedStreamingApiImpl(connectionPool)

    private val _capabilities = connectionPool.get().map { currentConnections ->
        currentConnections
            .flatMap { connectionSnapshot -> connectionSnapshot.capabilities.orEmpty() }
            .distinct()
    }

    init {
        bleConnectionGate?.setConnections(initialConnections)
    }

    override val deviceName: String
        get() = currentConfig.name

    override fun getCapabilities(): Flow<List<FHTTPTransportCapability>> {
        return _capabilities
    }

    override suspend fun <T> withLocalConnection(block: suspend () -> T): T {
        return if (bleConnectionGate == null) block() else bleConnectionGate.withBleAllowed(block)
    }

    private fun getCurrentConnectionSnapshotFlow(): Flow<ConnectionSnapshot?> {
        return connectionPool
            .get()
            .map { connectionsList ->
                if (connectionsList.isEmpty()) {
                    null
                } else {
                    connectionsList
                        .groupBy { connectionSnapshot -> getPriority(connectionSnapshot.status) }
                        .maxBy { (priority, _) -> priority }
                        .value
                        .let(::mergeSnapshots)
                }
            }
            .distinctUntilChanged()
    }

    fun startStatusCollection() {
        getCurrentConnectionSnapshotFlow()
            .onEach { connectionSnapshot ->
                val transportConnectionStatus = connectionSnapshot
                    ?.status
                    ?: FInternalTransportConnectionStatus.Disconnected(
                        FInternalDisconnectedReason.OTHER
                    )

                if (transportConnectionStatus is FInternalTransportConnectionStatus.Connected) {
                    listener.onStatusUpdate(
                        status = FInternalTransportConnectionStatus.Connected(
                            scope = scope,
                            deviceApi = this,
                            connectionTypes = transportConnectionStatus.connectionTypes
                        )
                    )
                } else {
                    listener.onStatusUpdate(transportConnectionStatus)
                }
            }
            .launchIn(scope)
    }

    override suspend fun tryUpdateConnectionConfig(
        config: FDeviceConnectionConfig<*>
    ): Result<Unit> {
        if (config !is FCombinedConnectionConfig) {
            info { "#tryUpdateConnectionConfig configs is not FCombinedConnectionConfig" }
            return Result.failure(IllegalArgumentException("Config $config has different type"))
        }
        if (currentConfig == config) {
            info { "#tryUpdateConnectionConfig configs are identical" }
            return Result.success(Unit)
        }
        info { "Start update child connection configs: $config" }

        return withLockResult(updateMutex) {
            if (currentConfig == config) {
                return@withLockResult Result.success(Unit)
            }

            runSuspendCatching {
                val newConnections = UpdateConfigDelegate.updateConnectionConfigUnsafe(
                    oldConnections = connections.value,
                    config = config,
                    factory = { connectionConfig ->
                        AutoReconnectConnection(
                            scope = scope,
                            initialConfig = connectionConfig,
                            connectionBuilder = connectionBuilder,
                            isAllowedFlow = bleConnectionGate?.getIsAllowedFlow(connectionConfig) ?: flowOf(true)
                        )
                    }
                )
                connections.value = newConnections
                bleConnectionGate?.setConnections(newConnections)
                currentConfig = config
            }
        }
    }

    override fun getDeviceHttpEngine(): HttpClientEngine {
        return httpEngine
    }

    override fun get(key: TransportMetaInfoKey): Flow<Result<Flow<TransportMetaInfoData?>>> {
        return metaInfoApi.get(key)
    }

    override fun getEvents(): Flow<StatusStreamingEvent> {
        return streamingApi.getEvents()
    }

    override suspend fun disconnect() {
        connections.value.forEach { connection ->
            runSuspendCatching { connection.disconnect() }
        }
    }
}
