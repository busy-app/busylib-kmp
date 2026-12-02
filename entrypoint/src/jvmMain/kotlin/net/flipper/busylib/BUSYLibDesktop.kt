package net.flipper.busylib

import com.flipperdevices.core.network.BUSYLibNetworkStateApi
import com.flipperdevices.core.network.BUSYLibNetworkStateApiNoop
import com.russhwolf.settings.ObservableSettings
import com.russhwolf.settings.PreferencesSettings
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CoroutineScope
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
import net.flipper.busylib.di.BUSYLibGraphDesktop
import net.flipper.eventbus.api.EventBusApi
import net.flipper.tools.debug.api.api.DebugToolsApi
import net.flipper.tools.drawtool.api.DrawToolStatusesApi
import net.flipper.tools.drawtool.api.DrawToolSyncApi
import net.flipper.tools.multistream.api.MultiStreamApi
import net.flipper.tools.oncall.api.OnCallSingletonApi
import kotlin.collections.forEach

@Inject
class BUSYLibDesktop(
    override val connectionService: FConnectionService,
    override val orchestrator: FDeviceOrchestrator,
    override val featureProvider: FFeatureProvider,
    override val firmwareUpdaterApi: FirmwareUpdaterApi,
    override val persistedStorage: FDevicePersistedStorage,
    override val multiStreamApi: MultiStreamApi,
    override val drawToolStatusesApi: DrawToolStatusesApi,
    override val drawToolSyncApi: DrawToolSyncApi,
    private val startUpListeners: Set<InternalBUSYLibStartupListener>,
    val onCallSingletonApi: OnCallSingletonApi,
    override val busyFirmwareDirectoryChannelApi: BusyFirmwareDirectoryChannelApi,
    override val eventBus: EventBusApi,
    override val debugToolsApi: DebugToolsApi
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
            observableSettings: ObservableSettings,
            hostApi: BUSYLibHostApi = BUSYLibHostApiStub("cloud.busy.app"),
            networkStateApi: BUSYLibNetworkStateApi = BUSYLibNetworkStateApiNoop()
        ): BUSYLibDesktop {
            val graph = createGraphFactory<BUSYLibGraphDesktop.Factory>().create(
                scope,
                principalApi,
                observableSettings,
                hostApi,
                networkStateApi,
                PreferencesSettings.Factory().create("busylib_settings")
            )
            return graph.busyLib
        }
    }
}
