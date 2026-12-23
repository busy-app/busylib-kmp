package net.flipper.bridge.connection.feature.wifi.impl

import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import net.flipper.bridge.connection.feature.common.api.FDeviceFeature
import net.flipper.bridge.connection.feature.common.api.FDeviceFeatureApi
import net.flipper.bridge.connection.feature.common.api.FDeviceFeatureKey
import net.flipper.bridge.connection.feature.common.api.FUnsafeDeviceFeatureApi
import net.flipper.bridge.connection.feature.events.api.FEventsFeatureApi
import net.flipper.bridge.connection.feature.events.api.get
import net.flipper.bridge.connection.feature.events.api.getMapped
import net.flipper.bridge.connection.feature.events.model.BusyLibUpdateEvent
import net.flipper.bridge.connection.feature.rpc.api.exposed.FRpcFeatureApi
import net.flipper.bridge.connection.feature.rpc.api.model.ConnectRequestConfig
import net.flipper.bridge.connection.feature.rpc.api.model.WifiIpMethod
import net.flipper.bridge.connection.feature.wifi.api.FWiFiFeatureApi
import net.flipper.bridge.connection.feature.wifi.api.model.BsbWifiStatus
import net.flipper.bridge.connection.feature.wifi.api.model.WiFiNetwork
import net.flipper.bridge.connection.feature.wifi.api.model.WiFiSecurity
import net.flipper.bridge.connection.feature.wifi.mapper.toBsbWifiSecurityMethod
import net.flipper.bridge.connection.feature.wifi.mapper.toBsbWifiStatusResponse
import net.flipper.bridge.connection.feature.wifi.mapper.toWiFiNetwork
import net.flipper.bridge.connection.feature.wifi.mapper.toWifiSecurityMethod
import net.flipper.bridge.connection.transport.common.api.FConnectedDeviceApi
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPDeviceApi
import net.flipper.bridge.connection.transport.common.api.serial.FHTTPTransportCapability
import net.flipper.bridge.connection.transport.common.api.serial.hasCapability
import net.flipper.busylib.core.di.BusyLibGraph
import net.flipper.busylib.core.wrapper.CResult
import net.flipper.busylib.core.wrapper.WrappedFlow
import net.flipper.busylib.core.wrapper.toCResult
import net.flipper.busylib.core.wrapper.wrap
import net.flipper.core.busylib.ktx.common.asFlow
import net.flipper.core.busylib.ktx.common.exponentialRetry
import net.flipper.core.busylib.ktx.common.orElse
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.error
import kotlin.time.Duration.Companion.seconds

private val POOLING_TIME = 3.seconds

class FWiFiFeatureApiImpl(
    private val rpcFeatureApi: FRpcFeatureApi,
    private val fEventsFeatureApi: FEventsFeatureApi?,
    private val scope: CoroutineScope,
    private val fHTTPDeviceApi: FHTTPDeviceApi?
) : FWiFiFeatureApi, LogTagProvider {
    override val TAG = "FWiFiFeatureApi"

    override fun getWifiStateFlow(): WrappedFlow<ImmutableList<WiFiNetwork>> {
        return flow {
            var networks = listOf<WiFiNetwork>()

            while (currentCoroutineContext().isActive) {
                val networksResponse = exponentialRetry {
                    rpcFeatureApi
                        .fRpcWifiApi
                        .getWifiNetworks()
                        .onFailure { error(it) { "Failed to get WiFi networks" } }
                }
                val newNetworkList = networksResponse.networks
                    .map { it.toWiFiNetwork() }
                    .groupBy { it.ssid }
                    .map { (_, networks) -> networks.maxWith(WiFiNetworkReplaceComparator()) }
                    .toMutableList()
                networks = networks.map { storedNetwork ->
                    val updatedNetwork = newNetworkList.find { storedNetwork.ssid == it.ssid }
                    if (updatedNetwork != null) {
                        newNetworkList.remove(updatedNetwork)
                        updatedNetwork
                    } else {
                        storedNetwork
                    }
                } + newNetworkList

                emit(networks.toPersistentList())

                delay(POOLING_TIME)
            }
        }.wrap()
    }

    private val wifiStatusSharedFlow = fEventsFeatureApi
        .getMapped<BusyLibUpdateEvent.Wifi, BsbWifiStatus>(
            scope = scope,
            initial = { couldConsume ->
                rpcFeatureApi
                    .fRpcWifiApi
                    .getWifiStatus(couldConsume)
                    .map { it.toBsbWifiStatusResponse() }
            },
            mapper = {
                it.toBsbWifiStatusResponse()
            }
        )
        .asFlow()
        .wrap()

    override fun getWifiStatusFlow(): WrappedFlow<BsbWifiStatus> {
        return wifiStatusSharedFlow
    }

    override suspend fun connect(
        ssid: String,
        password: String,
        security: WiFiSecurity.Supported
    ): CResult<Unit> {
        return rpcFeatureApi.fRpcWifiApi.connectWifi(
            ConnectRequestConfig(
                ssid = ssid,
                password = password,
                security = security
                    .toBsbWifiSecurityMethod()
                    .toWifiSecurityMethod(),
                ipConfig = ConnectRequestConfig.IpConfig(
                    ipMethod = WifiIpMethod.DHCP
                )
            )
        ).map { }.toCResult()
    }

    override suspend fun disconnect(): CResult<Unit> {
        return rpcFeatureApi.fRpcWifiApi.disconnectWifi()
            .map { }
            .onSuccess {
                val event = BusyLibUpdateEvent.Wifi(
                    ips = emptyList(),
                    state = BusyLibUpdateEvent.Wifi.State.Disconnected
                )
                fEventsFeatureApi?.onBusyLibEvent(event)
            }
            .toCResult()
    }

    override val isWifiEditingAllowed = fHTTPDeviceApi
        ?.let(::getHasLocalConnectionFlow)
        .orElse { false }
        .wrap()

    private fun getHasLocalConnectionFlow(httpDeviceApi: FHTTPDeviceApi): Flow<Boolean> = flow {
        httpDeviceApi.withLocalConnection {
            emitAll(httpDeviceApi.hasCapability(FHTTPTransportCapability.BB_LOCAL_CONNECTION))
        }
    }

    @Inject
    @ContributesIntoMap(BusyLibGraph::class, binding<FDeviceFeatureApi.Factory>())
    @FDeviceFeatureKey(FDeviceFeature.WIFI)
    class Factory : FDeviceFeatureApi.Factory {
        override suspend fun invoke(
            unsafeFeatureDeviceApi: FUnsafeDeviceFeatureApi,
            scope: CoroutineScope,
            connectedDevice: FConnectedDeviceApi
        ): FDeviceFeatureApi? {
            val fRpcFeatureApi = unsafeFeatureDeviceApi
                .get(FRpcFeatureApi::class)
                ?.await()
                ?: return null
            val fEventsFeatureApi = unsafeFeatureDeviceApi
                .get(FEventsFeatureApi::class)
                ?.await()

            return FWiFiFeatureApiImpl(
                rpcFeatureApi = fRpcFeatureApi,
                fEventsFeatureApi = fEventsFeatureApi,
                scope = scope,
                fHTTPDeviceApi = connectedDevice as? FHTTPDeviceApi
            )
        }
    }
}
