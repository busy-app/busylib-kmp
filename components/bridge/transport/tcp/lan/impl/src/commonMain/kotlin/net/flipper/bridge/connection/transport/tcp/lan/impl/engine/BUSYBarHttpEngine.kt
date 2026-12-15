package net.flipper.bridge.connection.transport.tcp.lan.impl.engine

import com.mayakapps.rwmutex.ReadWriteMutex
import com.mayakapps.rwmutex.withReadLock
import com.mayakapps.rwmutex.withWriteLock
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.takeFrom
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import net.flipper.bridge.connection.transport.common.api.serial.attributes.IgnoreRequestTimeoutKey
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.info
import net.flipper.core.busylib.log.warn

class BUSYBarHttpEngine(
    private val delegate: HttpClientEngine,
    private val host: String
) : HttpClientEngineBase("busy-bar"), LogTagProvider {
    override val TAG = "BUSYBarHttpEngine"
    override val config: HttpClientEngineConfig = delegate.config
    private val engineJob = SupervisorJob()
    private val rwMutex = ReadWriteMutex()
    private var closed = false

    @InternalAPI
    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        return rwMutex.withReadLock {
            check(closed.not() && engineJob.isActive) { "Engine is closed" }
            val newRequest = HttpRequestBuilder().takeFrom(data)

            newRequest.url.host = host

            if (data.attributes.getOrNull(IgnoreRequestTimeoutKey) == true) {
                info { "Warning: execute request without timeout" }
                val existingTimeout = data.getCapabilityOrNull(HttpTimeoutCapability)
                newRequest.timeout {
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    connectTimeoutMillis = existingTimeout?.connectTimeoutMillis
                    socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            }

            val newRequestData = newRequest.build()
            val requestCallContext = callContext()
            val closeHandle = engineJob.invokeOnCompletion { cause ->
                requestCallContext.cancel(CancellationException("Engine is closed", cause))
            }

            return@withReadLock try {
                delegate.execute(newRequestData)
            } finally {
                closeHandle.dispose()
            }
        }
    }

    override fun close() {
        engineJob.cancel()
        runBlocking {
            if (rwMutex.writeMutex.isLocked) {
                warn { "Mutex is locked, so close will be wait until request finished" }
            }
            rwMutex.withWriteLock {
                if (closed) {
                    return@withWriteLock
                }
                delegate.close()
                super.close()
                closed = true
            }
        }
    }

    override val supportedCapabilities: Set<HttpClientEngineCapability<*>>
        get() = delegate.supportedCapabilities
}
