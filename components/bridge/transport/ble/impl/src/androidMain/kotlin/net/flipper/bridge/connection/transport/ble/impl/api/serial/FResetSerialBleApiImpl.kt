package net.flipper.bridge.connection.transport.ble.impl.api.serial

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import net.flipper.bridge.connection.transport.ble.impl.BleConstants.RESET_RECHECK_INTERVAL
import net.flipper.bridge.connection.transport.ble.impl.serial.FResetSerialBleApi
import net.flipper.bridge.connection.transport.ble.impl.serial.readRequestCounter
import net.flipper.bridge.connection.transport.ble.impl.toUInt32ByteArray
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.debug
import net.flipper.core.busylib.log.error
import net.flipper.core.busylib.log.info
import no.nordicsemi.kotlin.ble.client.RemoteCharacteristic
import no.nordicsemi.kotlin.ble.core.WriteType

class FResetSerialBleApiImpl(
    scope: CoroutineScope,
    resetCharacteristicFlow: Flow<RemoteCharacteristic?>,
) : FResetSerialBleApi, LogTagProvider {
    override val TAG = "FResetSerialBleApi"

    private val characteristicSharedFlow = resetCharacteristicFlow
        .filterNotNull()
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    override suspend fun getRequestCounter(): Int {
        val counter = readRequestCounter { characteristicSharedFlow.first().read() }
        debug { "Receive request counter $counter" }
        return counter
    }

    override suspend fun reset() {
        error { "Reset requested" }
        val characteristic = characteristicSharedFlow.first()
        characteristic.write(0.toUInt32ByteArray(), WriteType.WITH_RESPONSE)
        info { "Characteristic written, waiting for reset..." }
        while (runSuspendCatching { getRequestCounter() }.getOrNull() != 0) {
            delay(RESET_RECHECK_INTERVAL)
        }
    }
}
