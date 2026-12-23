package net.flipper.bridge.connection.transport.ble.impl.serial

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.flipper.bridge.connection.transport.ble.impl.exception.FailedReadRequestCounterException
import net.flipper.bridge.connection.transport.ble.impl.toRequestCounter
import kotlin.coroutines.cancellation.CancellationException

/**
 * The Bluetooth stack reports a read timeout and a superseded read as [CancellationException],
 * which would silently end the caller instead of failing its request.
 */
internal suspend inline fun readRequestCounter(readPayload: () -> ByteArray): Int {
    return try {
        readPayload().toRequestCounter()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw FailedReadRequestCounterException(e)
    }
}
