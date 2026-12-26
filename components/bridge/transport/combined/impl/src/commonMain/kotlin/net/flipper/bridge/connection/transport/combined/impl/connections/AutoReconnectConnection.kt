package net.flipper.bridge.connection.transport.combined.impl.connections

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalDisconnectedReason
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.core.busylib.ktx.common.FlipperDispatchers
import net.flipper.core.busylib.ktx.common.getExponentialDelay
import net.flipper.core.busylib.ktx.common.withLockResult
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info

@OptIn(ExperimentalCoroutinesApi::class)
class AutoReconnectConnection(
    scope: CoroutineScope,
    initialConfig: FDeviceConnectionConfig<*>,
    private val connectionBuilder: FDeviceConfigToConnection,
    isAllowedFlow: Flow<Boolean>,
    private val dispatcher: CoroutineDispatcher = FlipperDispatchers.default
) : LogTagProvider {
    override val TAG = "AutoReconnectConnection"

    var config: FDeviceConnectionConfig<*> = initialConfig
        private set

    private val updateMutex = Mutex()
    private val connectionJob: Job

    private val initialStatus = FInternalTransportConnectionStatus.Connecting(
        connectionTypes = config.getTransportTypes()
    )

    val stateFlow: StateFlow<FInternalTransportConnectionStatus>
        field = MutableStateFlow<FInternalTransportConnectionStatus>(initialStatus)

    init {
        connectionJob = scope.launch {
            isAllowedFlow
                .distinctUntilChanged()
                .transformLatest { isAllowed ->
                    if (isAllowed) {
                        keepConnected(this@launch)
                        emit(Unit)
                    } else {
                        info { "Connection is not allowed now: $config" }
                        stateFlow.value = FInternalTransportConnectionStatus.Disconnected(
                            FInternalDisconnectedReason.OTHER
                        )
                    }
                }
                .first()
        }
    }

    private suspend fun keepConnected(connectionScope: CoroutineScope) {
        var retryCount = 0
        while (true) {
            // Mutex prevents creating a new WrappedConnectionInternal
            // while tryUpdateConnectionConfig is in progress
            val connection = withLockResult(updateMutex) {
                val currentConfig = config
                info { "AutoReconnectConnection: Connecting... $currentConfig" }
                // One WrappedConnectionInternal, one device api always
                WrappedConnectionInternal(
                    config = currentConfig,
                    connectionBuilder = connectionBuilder,
                    parentScope = connectionScope,
                    dispatcher = dispatcher
                )
            }
            info { "Created connection $connection" }

            val disconnectedStatus = try {
                connection.stateFlow
                    .onEach { connectionStatus ->
                        info { "Got connection status $connectionStatus" }
                        stateFlow.value = connectionStatus.toNotDisconnectedStatus()
                        if (connectionStatus is FInternalTransportConnectionStatus.Connected) {
                            retryCount = 0
                        }
                    }
                    .filterIsInstance<FInternalTransportConnectionStatus.Disconnected>()
                    .first()
            } finally {
                if (connectionScope.isActive) {
                    withContext(NonCancellable) { close(connection) }
                }
            }
            info { "Got disconnected event ${disconnectedStatus.reason}" }

            if (!disconnectedStatus.reason.isRecoverable) return

            delay(getExponentialDelay(retryCount))
            retryCount++
        }
    }

    private suspend fun close(connection: WrappedConnectionInternal) {
        stateFlow.update { status ->
            if (status is FInternalTransportConnectionStatus.Connected) initialStatus else status
        }
        connection.disconnect()
    }

    suspend fun tryUpdateConnectionConfig(
        newConfig: FDeviceConnectionConfig<*>
    ): Result<Unit> = withLockResult(updateMutex) {
        val currentState = stateFlow.first()
        if (currentState !is FInternalTransportConnectionStatus.Connected) {
            return@withLockResult if (config == newConfig) {
                Result.success(Unit)
            } else {
                Result.failure(
                    IllegalStateException("Cannot tryUpdateConnectionConfig: not connected")
                )
            }
        }

        return@withLockResult currentState.deviceApi
            .tryUpdateConnectionConfig(newConfig)
            .onSuccess { config = newConfig }
    }

    suspend fun disconnect() {
        connectionJob.cancelAndJoin()
    }

    private fun FInternalTransportConnectionStatus.toNotDisconnectedStatus(): FInternalTransportConnectionStatus {
        return when (this) {
            is FInternalTransportConnectionStatus.Disconnected ->
                if (reason.isRecoverable) {
                    initialStatus
                } else {
                    this
                }

            else -> this
        }
    }
}
