package net.flipper.core.ktor.util

import io.ktor.client.plugins.logging.LoggingConfig
import io.ktor.http.HttpHeaders
import net.flipper.core.ktor.logmask.OctetStreamBodyLogMask
import net.flipper.core.ktor.logmask.ScreenStreamingBodyLogMask
import net.flipper.core.ktor.logmask.SecretFieldLogMask

private val SENSITIVE_HEADERS = setOf(
    HttpHeaders.Authorization,
    HttpHeaders.Cookie,
    HttpHeaders.ProxyAuthorization,
    HttpHeaders.SetCookie
)

private val secretFieldLogMask = SecretFieldLogMask()
private val octetStreamBodyLogMask = OctetStreamBodyLogMask()
private val screenStreamingBodyLogMask = ScreenStreamingBodyLogMask()

fun LoggingConfig.minimizeBodyLogMessage(message: String): String {
    return message
        .let(secretFieldLogMask::mask)
        .let(octetStreamBodyLogMask::mask)
        .let(screenStreamingBodyLogMask::mask)
}

/**
 * Remove AUTH headers from logs
 */
fun LoggingConfig.sanitizeSensitiveHeaders() {
    sanitizeHeader { header ->
        SENSITIVE_HEADERS.any { sensitiveHeader ->
            sensitiveHeader.equals(header, ignoreCase = true)
        }
    }
}
