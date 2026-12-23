package net.flipper.bridge.connection.transport.combined.impl.connections.helpers

import kotlinx.coroutines.CoroutineScope
import net.flipper.bridge.connection.connectionbuilder.api.FDeviceConfigToConnection
import net.flipper.bridge.connection.transport.common.api.FConnectedDeviceApi
import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FTransportConnectionStatusListener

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
