package net.flipper.bridge.connection.transport.combined.impl.connections.helpers

import kotlinx.coroutines.CoroutineScope
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.common.api.FConnectedDeviceApi
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FTransportConnectionStatusListener

/**
 * Lets a test control every transport of a combined connection on its own: Bluetooth fails while the cloud works.
 *
 * A config from [builders] connects through its own [MockConnectionBuilder], any other config through a shared one.
 */
class RoutingConnectionBuilder(
    private val builders: Map<TestConfig, MockConnectionBuilder>
) : FDeviceConfigToConnection {
    private val defaultBuilder = MockConnectionBuilder()

    override suspend fun <API : FConnectedDeviceApi, CONFIG : FDeviceConnectionConfig<API>> connect(
        scope: CoroutineScope,
        config: CONFIG,
        listener: FTransportConnectionStatusListener
    ): Result<API> {
        val builder = builders.entries
            .firstOrNull { (testConfig, _) -> testConfig == config }
            ?.value
            ?: defaultBuilder
        return builder.connect(scope, config, listener)
    }
}
