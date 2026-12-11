package net.flipper.tools.oncall.api

import net.flipper.bridge.connection.feature.oncall.api.model.OnCallAnimation
import net.flipper.busylib.core.wrapper.WrappedStateFlow

interface OnCallSingletonApi {
    fun getOnCallState(): WrappedStateFlow<Boolean>
    fun start(animation: OnCallAnimation)
    fun stop()
}
