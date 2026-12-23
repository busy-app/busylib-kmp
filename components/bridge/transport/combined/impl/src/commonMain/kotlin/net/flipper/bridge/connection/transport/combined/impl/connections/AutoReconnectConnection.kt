package net.flipper.bridge.connection.transport.combined.impl.connections

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalDisconnectedReason
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.core.busylib.ktx.common.FlipperDispatchers
import net.flipper.core.busylib.ktx.common.getExponentialDelay
import net.flipper.core.busylib.ktx.common.withLockResult
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info

class AutoReconnectConnection(
    scope: CoroutineScope,
    initialConfig: FDeviceConnectionConfig<*>,
    private val connectionBuilder: FDeviceConfigToConnection,
    private val dispatcher: CoroutineDispatcher = FlipperDispatchers.default,
    private val isAllowedFlow: Flow<Boolean> = flowOf(true)
) : LogTagProvider {
    override val TAG = "AutoReconnectConnection"

    var config: FDeviceConnectionConfig<*> = initialConfig
        private set

    private val updateMutex = Mutex()
    private val connectionJob: Job

    private val initialStatus = FInternalTransportConnectionStatus.Connecting(
        connectionTypes = config.getTransportTypes()
    )

    private val notAllowedStatus = FInternalTransportConnectionStatus.Disconnected(
        reason = FInternalDisconnectedReason.OTHER
    )

    val stateFlow: StateFlow<FInternalTransportConnectionStatus>
        field = MutableStateFlow<FInternalTransportConnectionStatus>(initialStatus)

    init {
        connectionJob = scope.launch {
            var retryCount = 0
            while (isActive) {
                if (!isAllowedFlow.first()) {
                    info { "Connection $config is not allowed now, wait" }
                    stateFlow.emit(notAllowedStatus)
                    isAllowedFlow.first { isAllowed -> isAllowed }
                    stateFlow.emit(initialStatus)
                    retryCount = 0
                }
                // Mutex prevents creating a new WrappedConnectionInternal
                // while tryUpdateConnectionConfig is in progress
                val connection = withLockResult(updateMutex) {
                    val currentConfig = config
                    info { "AutoReconnectConnection: Connecting... $currentConfig" }
                    // One WrappedConnectionInternal, one device api always
                    WrappedConnectionInternal(
                        config = currentConfig,
                        connectionBuilder = connectionBuilder,
                        parentScope = this@launch,
                        dispatcher = dispatcher
                    )
                }
                info { "Created connection $connection" }

                val disconnectedStatus = merge(
                    connection.stateFlow
                        .onEach { connectionStatus ->
                            info { "Got connection status $connectionStatus" }
                            stateFlow.emit(connectionStatus.toNotDisconnectedStatus())
                            if (connectionStatus is FInternalTransportConnectionStatus.Connected) {
                                retryCount = 0
                            }
                        }
                        .filterIsInstance<FInternalTransportConnectionStatus.Disconnected>(),
                    isAllowedFlow
                        .filterNot { isAllowed -> isAllowed }
                        .map { notAllowedStatus }
                ).first()
                info { "Got disconnected event ${disconnectedStatus.reason}" }
                connection.disconnect()

                if (!disconnectedStatus.reason.isRecoverable) {
                    return@launch
                }

                if (isAllowedFlow.first()) {
                    delay(getExponentialDelay(retryCount))
                    retryCount++
                }
            }
        }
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
