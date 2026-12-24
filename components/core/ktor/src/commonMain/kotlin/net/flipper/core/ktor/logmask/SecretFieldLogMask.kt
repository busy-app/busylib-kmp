package net.flipper.core.ktor.logmask

internal class SecretFieldLogMask : LogMask {
    override fun mask(message: String): String {
        val result = StringBuilder()
        var index = 0
        while (true) {
            val value = findSecretValue(message, index) ?: break
            result.append(message, index, value.first).append(MASKED_VALUE).append('"')
            index = value.last + 2
        }
        return result.append(message, index, message.length).toString()
    }

    private fun findSecretValue(message: String, from: Int): IntRange? {
        val prefix = SECRET_FIELD_PREFIX_REGEX.find(message, from) ?: return null
        val valueStart = prefix.range.last + 1
        val valueEnd = findClosingQuote(message, valueStart) ?: return null
        return valueStart until valueEnd
    }

    private fun findClosingQuote(message: String, from: Int): Int? {
        var i = from
        while (i < message.length) {
            when (message[i]) {
                '\\' -> i += 2
                '"' -> return i
                else -> i++
            }
        }
        return null
    }

    companion object {
        private val SECRET_FIELD_NAMES = listOf(
            "password",
            "access_token",
            "refresh_token",
            "token",
            "auth_code",
            "code_verifier"
        )
        private val SECRET_FIELD_PREFIX_REGEX = Regex(
            pattern = """\x22(?:${SECRET_FIELD_NAMES.joinToString("|")})\x22\s*:\s*\x22""",
            option = RegexOption.IGNORE_CASE
        )
        private const val MASKED_VALUE = "***"
    }
}
