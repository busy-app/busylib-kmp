package net.flipper.busylib

import android.content.Context
import com.flipperdevices.core.network.BUSYLibAppActivityApi
import com.flipperdevices.core.network.BUSYLibNetworkStateApi
import com.flipperdevices.core.network.BUSYLibNetworkStateApiNoop
import com.russhwolf.settings.ObservableSettings
import com.russhwolf.settings.SharedPreferencesSettings
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CoroutineScope
import net.flipper.bridge.api.scanner.FlipperScanner
import net.flipper.bridge.connection.config.api.FDevicePersistedStorage
import net.flipper.bridge.connection.feature.provider.api.FFeatureProvider
import net.flipper.bridge.connection.orchestrator.api.FDeviceOrchestrator
import net.flipper.bridge.connection.service.api.FConnectionService
import net.flipper.bridge.device.firmwareupdate.updater.api.FirmwareUpdaterApi
import net.flipper.bsb.auth.principal.api.BUSYLibPrincipalApi
import net.flipper.bsb.cloud.api.BUSYLibHostApi
import net.flipper.bsb.cloud.api.BUSYLibHostApiStub
import net.flipper.bsb.cloud.rest.channel.api.BusyFirmwareDirectoryChannelApi
import net.flipper.bsb.watchers.api.InternalBUSYLibStartupListener
import net.flipper.busylib.di.BUSYLibGraphAndroid
import net.flipper.eventbus.api.EventBusApi
import net.flipper.tools.debug.api.api.DebugToolsApi
import net.flipper.tools.drawtool.api.DrawToolStatusesApi
import net.flipper.tools.drawtool.api.DrawToolSyncApi
import net.flipper.tools.multistream.api.MultiStreamApi
import no.nordicsemi.kotlin.ble.client.android.CentralManager

@Inject
@Suppress("LongParameterList")
class BUSYLibAndroid(
    override val connectionService: FConnectionService,
    override val orchestrator: FDeviceOrchestrator,
    override val featureProvider: FFeatureProvider,
    override val firmwareUpdaterApi: FirmwareUpdaterApi,
    override val persistedStorage: FDevicePersistedStorage,
    override val multiStreamApi: MultiStreamApi,
    override val drawToolStatusesApi: DrawToolStatusesApi,
    override val drawToolSyncApi: DrawToolSyncApi,
    override val busyFirmwareDirectoryChannelApi: BusyFirmwareDirectoryChannelApi,
    override val eventBus: EventBusApi,
    override val debugToolsApi: DebugToolsApi,
    val flipperScanner: FlipperScanner,
    val centralManager: CentralManager,
    private val startUpListeners: Set<InternalBUSYLibStartupListener>
) : BUSYLib {

    override fun launch() {
        startUpListeners.forEach {
            it.onLaunch()
        }
    }

    companion object {
        @Suppress("LongParameterList", "ForbiddenComment") // TODO: Move it to builder
        fun build(
            scope: CoroutineScope,
            principalApi: BUSYLibPrincipalApi,
            settings: ObservableSettings,
            // Android-specific factory
            context: Context,
            hostApi: BUSYLibHostApi = BUSYLibHostApiStub("cloud.busy.app"),
            networkStateApi: BUSYLibNetworkStateApi = BUSYLibNetworkStateApiNoop(),
            appActivityApi: BUSYLibAppActivityApi? = null
        ): BUSYLibAndroid {
            val graph = createGraphFactory<BUSYLibGraphAndroid.Factory>().create(
                scope,
                principalApi,
                settings,
                context,
                hostApi,
                networkStateApi,
                appActivityApi,
                SharedPreferencesSettings.Factory(context).create("busylib_settings")
            )
            return graph.busyLib
        }
    }
}
