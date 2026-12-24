package net.flipper.core.ktor.logmask

internal class ScreenStreamingBodyLogMask : LogMask {
    override fun mask(message: String): String {
        if (!message.contains(CONTENT_TYPE_HEADER, ignoreCase = true)) return message
        return replaceLogBody(message, REPLACEMENT)
    }

    companion object {
        private const val CONTENT_TYPE_HEADER = "content-type: image/bmp"
        private const val REPLACEMENT = "/** IMAGE BODY **/"
    }
}
