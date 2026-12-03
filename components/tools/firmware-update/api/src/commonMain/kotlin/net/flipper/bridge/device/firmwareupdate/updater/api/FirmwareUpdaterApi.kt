package net.flipper.bridge.device.firmwareupdate.updater.api

import net.flipper.bridge.device.firmwareupdate.updater.model.FwUpdateEvent
import net.flipper.bridge.device.firmwareupdate.updater.model.FwUpdateState
import net.flipper.bridge.device.firmwareupdate.updater.model.StartUpdateResponse
import net.flipper.busylib.core.wrapper.CResult
import net.flipper.busylib.core.wrapper.WrappedFlow
import net.flipper.busylib.core.wrapper.WrappedStateFlow

interface FirmwareUpdaterApi {
    val state: WrappedStateFlow<FwUpdateState>
    val events: WrappedFlow<FwUpdateEvent>

    /**
     * Force stop firmware download if possible
     */
    suspend fun stopFirmwareUpdate(): CResult<Unit>
    suspend fun startUpdateInstall(): StartUpdateResponse

    @Deprecated(
        message = "Always asks the bar to check, which changes nothing over LAN",
        replaceWith = ReplaceWith("startUpdateCheck()")
    )
    suspend fun checkForUpdates(): CResult<Unit>

    suspend fun startUpdateCheck(): CResult<Unit>
}
