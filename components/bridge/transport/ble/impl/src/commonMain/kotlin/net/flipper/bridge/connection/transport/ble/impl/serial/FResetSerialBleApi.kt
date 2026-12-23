package net.flipper.bridge.connection.transport.ble.impl.serial

interface FResetSerialBleApi {
    suspend fun getRequestCounter(): Int
    suspend fun reset()
}
