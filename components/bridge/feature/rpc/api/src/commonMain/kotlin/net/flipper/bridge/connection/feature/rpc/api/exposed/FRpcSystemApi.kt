package net.flipper.bridge.connection.feature.rpc.api.exposed

import net.flipper.bridge.connection.feature.rpc.api.model.BusyBarStatus
import net.flipper.bridge.connection.feature.rpc.api.model.BusyBarStatusDevice
import net.flipper.bridge.connection.feature.rpc.api.model.BusyBarStatusPower
import net.flipper.bridge.connection.feature.rpc.api.model.BusyBarStatusSystem
import net.flipper.bridge.connection.feature.rpc.api.model.BusyBarVersion
import net.flipper.bridge.connection.feature.rpc.api.model.StatusFirmware

interface FRpcSystemApi {
    suspend fun getVersion(): Result<BusyBarVersion>

    suspend fun getStatus(): Result<BusyBarStatus>
    suspend fun getDeviceStatus(directOnly: Boolean = false): Result<BusyBarStatusDevice>
    suspend fun getStatusFirmware(): Result<StatusFirmware>
    suspend fun getStatusSystem(): Result<BusyBarStatusSystem>
    suspend fun getStatusPower(): Result<BusyBarStatusPower>
}
