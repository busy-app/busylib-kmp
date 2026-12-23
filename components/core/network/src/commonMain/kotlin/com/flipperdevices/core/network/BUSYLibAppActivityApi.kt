package com.flipperdevices.core.network

import net.flipper.busylib.core.wrapper.WrappedStateFlow

interface BUSYLibAppActivityApi {
    val isAppActiveFlow: WrappedStateFlow<Boolean>
    val isInternetAvailableFlow: WrappedStateFlow<Boolean>
}
