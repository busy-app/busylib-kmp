package net.flipper.core.ktor

import io.ktor.serialization.WebsocketContentConverter
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.util.reflect.TypeInfo
import io.ktor.utils.io.charsets.Charset
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.serialization.json.Json
import net.flipper.busylib.kmp.components.core.buildkonfig.BuildKonfig
import net.flipper.core.busylib.log.LogTagProvider
import net.flipper.core.busylib.log.verbose
import net.flipper.core.ktor.logmask.SecretFieldLogMask

internal class LoggingWebsocketConverter(
    json: Json,
) : WebsocketContentConverter, LogTagProvider {
    override val TAG = "LoggingWebsocketConverter"
    private val delegate = KotlinxWebsocketSerializationConverter(json)
    private val secretFieldLogMask = SecretFieldLogMask()

    override suspend fun serialize(
        charset: Charset,
        typeInfo: TypeInfo,
        value: Any?
    ): Frame {
        val frame = delegate.serialize(charset, typeInfo, value)
        val text = when (frame) {
            is Frame.Text -> frame.readText()

            else -> frame.toString()
        }
        verbose { ">>>>>>> ${secretFieldLogMask.mask(text)}" }
        return frame
    }

    override suspend fun deserialize(
        charset: Charset,
        typeInfo: TypeInfo,
        content: Frame
    ): Any? {
        val text = when (content) {
            is Frame.Text -> content.readText()

            else -> content.toString()
        }
        if (BuildKonfig.IS_EVENT_SPAM_LOG_ENABLED) {
            verbose { "<<<<<<< ${secretFieldLogMask.mask(text)}" }
        }
        if (delegate.isApplicable(content)) {
            val result = delegate.deserialize(charset, typeInfo, content)
            return result
        } else {
            return null
        }
    }

    override fun isApplicable(frame: Frame): Boolean {
        return true
    }
}
