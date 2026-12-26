package net.flipper.bridge.connection.transport.combined.impl.policy

import com.flipperdevices.busylib.core.network.BUSYLibAndroidNetworkStateApi
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import net.flipper.bridge.connection.transport.combined.BluetoothFallbackConfig
import net.flipper.busylib.core.di.BusyLibGraph
import kotlin.time.Duration.Companion.seconds

@Inject
@OptIn(ExperimentalCoroutinesApi::class)
@ContributesBinding(
    scope = BusyLibGraph::class,
    binding = binding<BluetoothFallbackPolicy>(),
    replaces = [PermanentBluetoothPolicy::class]
)
class CloudFirstBluetoothPolicy(
    private val networkStateApi: BUSYLibAndroidNetworkStateApi,
    private val config: BluetoothFallbackConfig
) : BluetoothFallbackPolicy {

    override fun isBluetoothNeeded(isPreferredConnectedFlow: Flow<Boolean>): Flow<Boolean> {
        return combine(
            isPreferredConnectedFlow,
            isCloudUnreachable(isPreferredConnectedFlow),
            networkStateApi.isInternetAvailableFlow
        ) { isPreferredConnected, isCloudUnreachable, isInternetAvailable ->
            val isPushExpected = isInternetAvailable && config.isTimerPushSupported
            isCloudUnreachable || (!isPreferredConnected && !isPushExpected)
        }
            .distinctUntilChanged()
            .transformLatest { isNeeded ->
                if (!isNeeded) delay(STOP_TIMEOUT)
                emit(isNeeded)
            }
    }

    // The cloud connection is closed in background on purpose, so the last foreground answer stays valid there
    private fun isCloudUnreachable(isPreferredConnectedFlow: Flow<Boolean>): Flow<Boolean> {
        return networkStateApi.isNetworkAvailableFlow
            .flatMapLatest { isNetworkAvailable ->
                if (isNetworkAvailable) awaitCloud(isPreferredConnectedFlow) else emptyFlow()
            }
            .onStart { emit(false) }
    }

    private fun awaitCloud(isPreferredConnectedFlow: Flow<Boolean>): Flow<Boolean> {
        return isPreferredConnectedFlow.transformLatest { isPreferredConnected ->
            if (!isPreferredConnected) delay(CLOUD_CONNECT_TIMEOUT)
            emit(!isPreferredConnected)
        }
    }

    companion object {
        private val CLOUD_CONNECT_TIMEOUT = 5.seconds
        private val STOP_TIMEOUT = 30.seconds
    }
}
