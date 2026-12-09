package net.flipper.core.ktor.logmask

internal interface LogMask {
    fun mask(message: String): String
}
