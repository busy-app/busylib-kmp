package net.flipper.bridge.connection.transport.ble.impl.ios.serial

import kotlinx.coroutines.delay
import net.flipper.bridge.connection.transport.ble.api.FBleDeviceConnectionConfig
import net.flipper.bridge.connection.transport.ble.impl.BleConstants.RESET_RECHECK_INTERVAL
import net.flipper.bridge.connection.transport.ble.impl.ios.peripheral.FPeripheralApi
import net.flipper.bridge.connection.transport.ble.impl.serial.FResetSerialBleApi
import net.flipper.bridge.connection.transport.ble.impl.serial.readRequestCounter
import net.flipper.bridge.connection.transport.ble.impl.toUInt32ByteArray
import net.flipper.core.busylib.ktx.common.runSuspendCatching
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.debug
import net.flipper.core.busylib.log.info

class FIOSResetSerialBleApiImpl(
    private val fPeripheralApi: FPeripheralApi,
    private val config: FBleDeviceConnectionConfig,
) : FResetSerialBleApi, LogTagProvider {
    override val TAG = "FResetSerialBleApi"

    override suspend fun getRequestCounter(): Int {
        val counter = readRequestCounter { fPeripheralApi.readValue(config.serialConfig.resetCharUuid) }
        debug { "Receive request counter $counter" }
        return counter
    }

    override suspend fun reset() {
        fPeripheralApi.writeValue(
            characteristicUuid = config.serialConfig.resetCharUuid,
            data = 0.toUInt32ByteArray(),
        )
        info { "Reset command written, waiting for request counter to be zero" }
        while (runSuspendCatching { getRequestCounter() }.getOrNull() != 0) {
            delay(RESET_RECHECK_INTERVAL)
        }
        info { "Reset success" }
    }
}
