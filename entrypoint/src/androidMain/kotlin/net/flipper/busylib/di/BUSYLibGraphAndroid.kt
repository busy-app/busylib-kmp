package net.flipper.busylib.di

import android.content.Context
import com.flipperdevices.busylib.core.network.BUSYLibAndroidNetworkStateApi
import com.flipperdevices.core.network.BUSYLibNetworkStateApi
import com.russhwolf.settings.ObservableSettings
import com.russhwolf.settings.Settings
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.CoroutineScope
import net.flipper.bridge.connection.transport.combined.BluetoothFallbackConfig
import net.flipper.bsb.auth.principal.api.BUSYLibPrincipalApi
import net.flipper.bsb.cloud.api.BUSYLibHostApi
import net.flipper.busylib.BUSYLibAndroid
import net.flipper.busylib.core.di.BusyLibGraph

@DependencyGraph(BusyLibGraph::class)
internal interface BUSYLibGraphAndroid {
    val busyLib: BUSYLibAndroid

    @Binds
    val BUSYLibAndroidNetworkStateApi.bind: BUSYLibNetworkStateApi

    @DependencyGraph.Factory
    fun interface Factory {
        @Suppress("LongParameterList")
        fun create(
            @Provides scope: CoroutineScope,
            @Provides principalApi: BUSYLibPrincipalApi,
            @Provides observableSettings: ObservableSettings,
            // Android-specific factory
            @Provides context: Context,
            @Provides hostApi: BUSYLibHostApi,
            @Provides networkStateApi: BUSYLibAndroidNetworkStateApi,
            @Provides bluetoothFallbackConfig: BluetoothFallbackConfig,
            @Provides settings: Settings
        ): BUSYLibGraphAndroid
    }
}
