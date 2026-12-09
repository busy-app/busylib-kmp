package net.flipper.core.ktor.logmask

internal fun replaceLogBody(message: String, replacement: String): String {
    val iStart = message.indexOf("BODY START")
    val iEnd = message.indexOf("BODY END")
    if (iStart == -1 || iEnd == -1) return message
    return message.replaceRange(iStart, iEnd, replacement) + "\n"
}
