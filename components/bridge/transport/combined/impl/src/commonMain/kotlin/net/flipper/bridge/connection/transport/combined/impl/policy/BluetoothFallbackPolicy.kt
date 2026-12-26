package net.flipper.bridge.connection.transport.combined.impl.policy

import kotlinx.coroutines.flow.Flow

interface BluetoothFallbackPolicy {
    fun isBluetoothNeeded(isPreferredConnectedFlow: Flow<Boolean>): Flow<Boolean>
}
