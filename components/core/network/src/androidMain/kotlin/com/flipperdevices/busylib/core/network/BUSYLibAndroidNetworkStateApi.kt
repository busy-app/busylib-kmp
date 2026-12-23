package com.flipperdevices.busylib.core.network

import androidx.lifecycle.Lifecycle
import com.flipperdevices.core.network.BUSYLibNetworkStateApi
import net.flipper.busylib.core.wrapper.WrappedStateFlow

interface BUSYLibAndroidNetworkStateApi : BUSYLibNetworkStateApi {
    val isInternetAvailableFlow: WrappedStateFlow<Boolean>

    /**
     * Registers a lifecycle to be tracked for determining network availability.
     * Network will only be considered available when any of the registered lifecycles
     * are at least in [expectedState]. Call this for foreground services to ensure
     * network requests respect Android 15's process lifecycle requirements.
     *
     * @param lifecycle The lifecycle to track (e.g., from a LifecycleService)
     * @param expectedState The minimum lifecycle state required for this lifecycle
     *  to be considered active. Defaults to [Lifecycle.State.STARTED].
     */
    fun addLifecycle(lifecycle: Lifecycle, expectedState: Lifecycle.State = Lifecycle.State.STARTED)
}
