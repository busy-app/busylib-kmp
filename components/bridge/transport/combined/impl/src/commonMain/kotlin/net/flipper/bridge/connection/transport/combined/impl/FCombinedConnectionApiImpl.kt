package net.flipper.bridge.connection.transport.combined.impl

import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.combined.FCombinedConnectionApi
import net.flipper.bridge.connection.transport.combined.FCombinedConnectionConfig
import net.flipper.bridge.connection.transport.combined.impl.connections.AutoReconnectConnection
import net.flipper.bridge.connection.transport.combined.impl.connections.ConnectionSnapshot
import net.flipper.bridge.connection.transport.combined.impl.connections.SharedConnectionPool
import net.flipper.bridge.connection.transport.combined.impl.metakey.CombinedMetaInfoApiImpl
import net.flipper.bridge.connection.transport.combined.impl.policy.BluetoothFallbackPolicy
import net.flipper.bridge.connection.transport.combined.impl.streaming.FCombinedStreamingApiImpl
import net.flipper.bridge.connection.transport.combined.impl.utils.UpdateConfigDelegate
import net.flipper.bridge.connection.transport.combined.impl.utils.hasType
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalDisconnectedReason
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionType
import net.flipper.bridge.connection.transport.common.api.FTransportConnectionStatusListener
import net.flipper.bridge.connection.transport.common.api.meta.TransportMetaInfoData
import net.flipper.bridge.connection.transport.common.api.meta.TransportMetaInfoKey
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPTransportCapability
import net.flipper.bridge.connection.transport.common.api.serial.FStatusStreamingApi
import net.flipper.bridge.connection.transport.common.api.serial.StatusStreamingEvent
import net.flipper.bridge.connection.transport.common.api.serial.hasCapability
import net.flipper.core.busylib.ktx.common.FlipperDispatchers
import net.flipper.core.busylib.ktx.common.combine
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.ktx.common.withLockResult
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FCombinedConnectionApiImpl(
    private var currentConfig: FCombinedConnectionConfig,
    private val listener: FTransportConnectionStatusListener,
    private val connectionBuilder: FDeviceConfigToConnection,
    private val bluetoothFallbackPolicy: BluetoothFallbackPolicy,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = FlipperDispatchers.default
) : FCombinedConnectionApi, LogTagProvider, FStatusStreamingApi {
    override val TAG = "FCombinedConnectionApi"

    private val isDirectConnectionRequestedFlow = MutableStateFlow(false)

    // Visible for testing
    val connections: StateFlow<List<AutoReconnectConnection>>
        field = MutableStateFlow(emptyList<AutoReconnectConnection>())

    private val isBluetoothNeededFlow = connections
        .filter { currentConnections -> currentConnections.isNotEmpty() }
        .flatMapLatest(::isBluetoothNeeded)
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    private val isBluetoothAllowedFlow = isDirectConnectionRequestedFlow
        .flatMapLatest { isRequested -> if (isRequested) flowOf(true) else isBluetoothNeededFlow }

    init {
        connections.value = currentConfig.connectionConfigs.map(::createConnection)
    }

    private val connectionPool = SharedConnectionPool(
        scope = scope,
        connectionsFlow = connections
    )

    private val updateMutex = Mutex()

    private val metaInfoApi = CombinedMetaInfoApiImpl(connectionPool)
    private val streamingApi = FCombinedStreamingApiImpl(connectionPool)

    private val _capabilities = connectionPool.get().map { currentConnections ->
        currentConnections
            .flatMap { connectionSnapshot -> connectionSnapshot.capabilities.orEmpty() }
            .distinct()
    }

    private val directConnectionFlow = hasCapability(FHTTPTransportCapability.BB_DIRECT_CONNECTION)
        .distinctUntilChanged()
        .onStart { isDirectConnectionRequestedFlow.value = true }
        .onCompletion { isDirectConnectionRequestedFlow.value = false }
        .shareIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(
                stopTimeout = DIRECT_CONNECTION_STOP_TIMEOUT,
                replayExpiration = Duration.ZERO
            ),
            replay = 1
        )

    private val httpEngine = FCombinedHttpEngine(connectionPool, connections, directConnectionFlow)

    override val deviceName: String
        get() = currentConfig.name

    override fun getCapabilities(): Flow<List<FHTTPTransportCapability>> {
        return _capabilities
    }

    override fun requestDirectConnection(): Flow<Boolean> {
        return directConnectionFlow
    }

    private fun createConnection(config: FDeviceConnectionConfig<*>): AutoReconnectConnection {
        return AutoReconnectConnection(
            scope = scope,
            initialConfig = config,
            connectionBuilder = connectionBuilder,
            isAllowedFlow = if (config.hasType(FInternalTransportConnectionType.BLE)) {
                isBluetoothAllowedFlow
            } else {
                flowOf(true)
            },
            dispatcher = dispatcher
        )
    }

    private fun isBluetoothNeeded(currentConnections: List<AutoReconnectConnection>): Flow<Boolean> {
        val preferredConnections = currentConnections.filterNot { connection ->
            connection.config.hasType(FInternalTransportConnectionType.BLE)
        }
        val hasCloud = preferredConnections.any { connection ->
            connection.config.hasType(FInternalTransportConnectionType.CLOUD)
        }
        if (!hasCloud) return flowOf(true)

        val isPreferredConnectedFlow = preferredConnections
            .map { connection -> connection.stateFlow }
            .combine()
            .map { statuses -> statuses.any { status -> status is FInternalTransportConnectionStatus.Connected } }
            .distinctUntilChanged()
        return bluetoothFallbackPolicy.isBluetoothNeeded(isPreferredConnectedFlow)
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
                    factory = ::createConnection
                )
                connections.value = newConnections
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

    companion object {
        private val DIRECT_CONNECTION_STOP_TIMEOUT = 30.seconds
    }
}
