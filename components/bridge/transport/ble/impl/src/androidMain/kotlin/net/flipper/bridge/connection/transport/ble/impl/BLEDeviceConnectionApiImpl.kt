package net.flipper.bridge.connection.transport.ble.impl

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.flipper.bridge.connection.transport.ble.api.BleDeviceConnectionApi
import net.flipper.bridge.connection.transport.ble.api.FBleApi
import net.flipper.bridge.connection.transport.ble.api.FBleDeviceConnectionConfig
import net.flipper.bridge.connection.transport.ble.impl.BleConstants.CONNECT_TIME
import net.flipper.bridge.connection.transport.ble.impl.api.FAndroidBleApiImpl
import net.flipper.bridge.connection.transport.ble.impl.api.serial.SerialApiFactory
import net.flipper.bridge.connection.transport.ble.impl.api.stream.AndroidStreamApiFactory
import net.flipper.bridge.connection.transport.ble.impl.exception.BLEConnectionPermissionException
import net.flipper.bridge.connection.transport.ble.impl.exception.FailedConnectToDeviceException
import net.flipper.bridge.connection.transport.ble.impl.exception.FailedDiscoverServicesException
import net.flipper.bridge.connection.transport.ble.impl.exception.NoFoundDeviceException
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionStatus
import net.flipper.bridge.connection.transport.common.api.FTransportConnectionStatusListener
import net.flipper.busylib.core.di.BusyLibGraph
import net.flipper.core.busylib.ktx.common.mapSuspendCatching
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.debug
import net.flipper.core.busylib.log.error
import net.flipper.core.busylib.log.info
import no.nordicsemi.kotlin.ble.client.RemoteService
import no.nordicsemi.kotlin.ble.client.RemoteServices
import no.nordicsemi.kotlin.ble.client.android.CentralManager
import no.nordicsemi.kotlin.ble.client.android.Peripheral
import no.nordicsemi.kotlin.ble.client.exception.ConnectionFailedException
import no.nordicsemi.kotlin.ble.core.Manager
import no.nordicsemi.kotlin.ble.core.Phy
import no.nordicsemi.kotlin.ble.core.exception.BluetoothException
import no.nordicsemi.kotlin.ble.core.exception.GattException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration

@Inject
@ContributesBinding(BusyLibGraph::class, binding<BleDeviceConnectionApi>())
class BLEDeviceConnectionApiImpl(
    private val context: Context,
    private val centralManager: CentralManager,
    private val serialApiFactory: SerialApiFactory
) : BleDeviceConnectionApi, LogTagProvider {
    override val TAG = "BleDeviceConnectionApi"

    override suspend fun connect(
        scope: CoroutineScope,
        config: FBleDeviceConnectionConfig,
        listener: FTransportConnectionStatusListener
    ): Result<FBleApi> = runSuspendCatching {
        connectUnsafe(scope, config, listener)
    }

    /**
     * A failure or cancellation after a successful [CentralManager.connect] leaves the peripheral
     * connected with no owner: nobody disconnects it, the next connect() short-circuits on the
     * stale connected state and every GATT request fails instantly. Release the peripheral so the
     * next attempt starts from a disconnected state.
     */
    private suspend fun releasePeripheralAndRethrow(
        device: Peripheral,
        cause: Throwable
    ): Nothing {
        withContext(NonCancellable) {
            runSuspendCatching { device.disconnect() }
                .onFailure { t -> error(t) { "Failed to release peripheral after failed connect" } }
        }
        throw cause
    }

    @Suppress("ThrowsCount")
    private suspend fun connectUnsafe(
        scope: CoroutineScope,
        config: FBleDeviceConnectionConfig,
        listener: FTransportConnectionStatusListener
    ): FBleApi {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            throw BLEConnectionPermissionException()
        }
        listener.onStatusUpdate(FInternalTransportConnectionStatus.Connecting(config.getTransportTypes()))
        centralManager.state.first { state -> state == Manager.State.POWERED_ON }
        info { "Finding device..." }
        val device = centralManager.getPeripheralById(config.macAddress)
            ?: throw NoFoundDeviceException()
        info { "Device found (${device.address}/$device), try to connect..." }
        return try {
            connectPeripheral(device)
            info { "Device connected!" }
            withTimeoutOrNull(CONNECT_TIME) {
                buildBleApi(scope, config, listener, device)
            } ?: throw FailedConnectToDeviceException()
        } catch (e: TimeoutCancellationException) {
            error(e) { "Bluetooth request timed out" }
            releasePeripheralAndRethrow(device, FailedConnectToDeviceException())
        } catch (e: CancellationException) {
            // Timeout in connect() or scope teardown aborted the setup mid-flight
            releasePeripheralAndRethrow(device, e)
        } catch (e: FailedConnectToDeviceException) {
            releasePeripheralAndRethrow(device, e)
        } catch (e: FailedDiscoverServicesException) {
            releasePeripheralAndRethrow(device, e)
        } catch (e: BluetoothException) {
            // Nordic transport failures: PeripheralNotConnected, BondingFailed, PeripheralClosed
            releasePeripheralAndRethrow(device, e)
        } catch (e: GattException) {
            // Nordic GATT request failures: OperationFailedException from MTU request
            releasePeripheralAndRethrow(device, e)
        } catch (e: SecurityException) {
            // BLUETOOTH_CONNECT permission revoked between the initial check and a GATT request
            releasePeripheralAndRethrow(device, e)
        } catch (t: Throwable) {
            error(t) { "Failed to determine exception type" }
            throw t
        }
    }

    private suspend fun connectPeripheral(device: Peripheral) {
        if (tryConnectDirectly(device)) return
        if (!device.hasBondInformation) throw FailedConnectToDeviceException()

        info { "Device is not around, wait for it with auto connect" }
        centralManager.connect(
            device,
            CentralManager.ConnectionOptions.AutoConnect(automaticallyRequestHighestValueLength = false)
        )
    }

    private suspend fun tryConnectDirectly(device: Peripheral): Boolean {
        return withTimeoutOrNull(CONNECT_TIME) {
            try {
                centralManager.connect(
                    device,
                    CentralManager.ConnectionOptions.Direct(
                        timeout = Duration.INFINITE,
                        automaticallyRequestHighestValueLength = false
                    )
                )
                true
            } catch (e: ConnectionFailedException) {
                error(e) { "Failed to connect directly" }
                false
            }
        } ?: false
    }

    private suspend fun buildBleApi(
        scope: CoroutineScope,
        config: FBleDeviceConnectionConfig,
        listener: FTransportConnectionStatusListener,
        device: Peripheral
    ): FBleApi {
        if (!device.isConnected) {
            info { "Device failed to connect, so throw exception" }
            throw FailedConnectToDeviceException()
        }
        listener.onStatusUpdate(FInternalTransportConnectionStatus.Connecting(config.getTransportTypes()))

        if (!device.hasBondInformation) {
            device.createBond()
            info { "Create bond with device" }
        }

        info { "Request the highest mtu" }
        device.requestHighestValueLength()

        info { "Wait for service discovered" }
        val services = discoverServices(scope, device)
        info { "Services discovered: ${services.value.map { it.uuid }}" }

        info { "Request LE 2M PHY" }
        device.setPreferredPhy(txPhy = Phy.PHY_LE_2M)

        val serialApi = serialApiFactory.build(
            config = config.serialConfig,
            services = services,
            scope = scope,
            onResetServices = {
                info { "Requested refresh cache" }
                device.refreshCache()
            }
        )
        info { "Created serial api" }
        val streamingApi = AndroidStreamApiFactory.buildStreamingApi(
            config.statusStreamingConfig,
            services,
            scope
        )
        val bleApi = FAndroidBleApiImpl(
            peripheral = device,
            scope = scope,
            services = services,
            serialApi = serialApi,
            currentConfig = config,
            listener = listener,
            streamingApi = streamingApi
        )
        info { "Created ble api" }
        bleApi.startStatusCollection()
        return bleApi
    }

    private suspend fun discoverServices(
        scope: CoroutineScope,
        device: Peripheral
    ): StateFlow<List<RemoteService>> {
        info { "Wait for service discovered" }
        val servicesFlow = device.services()
            .onEach {
                debug { "Services state is $it" }
            }

        val discoveredServices = servicesFlow.mapNotNull { state ->
            when (state) {
                is RemoteServices.Failed -> {
                    val t = FailedDiscoverServicesException("Failed get service: ${state.reason}")
                    Result.failure(t)
                }

                is RemoteServices.Discovered -> Result.success(state.services)

                RemoteServices.Discovering,
                RemoteServices.Unknown -> null
            }
        }.first()
            .onFailure {
                error(it) { "Failed to discover service" }
            }
            .getOrNull()

        return if (discoveredServices == null) {
            runSuspendCatching {
                info { "Refreshing GATT cache" }
                device.refreshCache()
            }.mapSuspendCatching {
                info { "GATT cache refreshed" }
                discoverServices(scope, device)
            }.onFailure { error(it) { "Failed to refresh GATT cache, continuing" } }
                .getOrThrow()
        } else {
            servicesFlow
                .filterIsInstance<RemoteServices.Discovered>()
                .map { it.services }
                .stateIn(scope, SharingStarted.Eagerly, discoveredServices)
        }
    }
}
