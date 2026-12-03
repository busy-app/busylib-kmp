package net.flipper.tools.oncall.impl.watcher

import com.sun.jna.Platform
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.flipper.bridge.connection.feature.oncall.api.model.OnCallAnimation
import net.flipper.bsb.watchers.api.InternalBUSYLibStartupListener
import net.flipper.busylib.core.di.BusyLibGraph
import net.flipper.core.busylib.ktx.common.FlipperDispatchers
import net.flipper.core.busylib.ktx.common.SingleJobMode
import net.flipper.core.busylib.ktx.common.TickFlow
import net.flipper.core.busylib.ktx.common.asSingleJobScope
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.TaggedLogger
import net.flipper.core.busylib.log.info
import net.flipper.tools.oncall.api.OnCallSingletonApi
import kotlin.time.Duration.Companion.seconds

@Inject
@ContributesIntoSet(BusyLibGraph::class, binding<InternalBUSYLibStartupListener>())
class JvmMicrophoneOnCallWatcher(
    scope: CoroutineScope,
    private val onCallSingletonApi: OnCallSingletonApi,
    private val jvmMicrophoneUsageDetector: JvmMicrophoneUsageDetector
) : InternalBUSYLibStartupListener, LogTagProvider by TaggedLogger("JvmMicrophoneOnCallWatcher") {
    private val singleJobScope = scope.asSingleJobScope()

    override fun onLaunch() {
        if (!Platform.isWindows() && !Platform.isMac()) return
        singleJobScope.launch(SingleJobMode.SKIP_IF_RUNNING) {
            TickFlow(POLL_INTERVAL)
                .map { jvmMicrophoneUsageDetector.isMicrophoneInUse() }
                .flowOn(FlipperDispatchers.default)
                .distinctUntilChanged()
                .collect { isInUse ->
                    info { "#onLaunch microphone in use: $isInUse" }
                    if (isInUse) onCallSingletonApi.start(OnCallAnimation.ON_CALL) else onCallSingletonApi.stop()
                }
        }
    }

    companion object {
        private val POLL_INTERVAL = 2.seconds
    }
}
