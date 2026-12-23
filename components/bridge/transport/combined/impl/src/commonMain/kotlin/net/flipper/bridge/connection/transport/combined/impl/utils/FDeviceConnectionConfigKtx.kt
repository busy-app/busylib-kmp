package net.flipper.bridge.connection.transport.combined.impl.utils

import net.flipper.bridge.connection.transport.common.api.FDeviceConnectionConfig
import net.flipper.bridge.connection.transport.common.api.FInternalTransportConnectionType

internal fun FDeviceConnectionConfig<*>.hasType(type: FInternalTransportConnectionType): Boolean {
    return getTransportTypes().contains(type)
}
