package net.flipper.core.ktor.logmask

import io.ktor.http.ContentType

internal class OctetStreamBodyLogMask : LogMask {
    override fun mask(message: String): String {
        if (!message.contains(CONTENT_TYPE_HEADER)) return message
        return replaceLogBody(message, REPLACEMENT)
    }

    companion object {
        private val CONTENT_TYPE_HEADER = "Content-Type: ${ContentType.Application.OctetStream}"
        private const val REPLACEMENT = "/** OCTET_STREAM BODY **/"
    }
}
