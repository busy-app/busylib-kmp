package net.flipper.bridge.connection.transport.combined.impl.policy

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import net.flipper.busylib.core.di.BusyLibGraph

@Inject
@ContributesBinding(BusyLibGraph::class, binding<BluetoothFallbackPolicy>())
class PermanentBluetoothPolicy : BluetoothFallbackPolicy {
    override fun isBluetoothNeeded(isPreferredConnectedFlow: Flow<Boolean>): Flow<Boolean> = flowOf(true)
}
