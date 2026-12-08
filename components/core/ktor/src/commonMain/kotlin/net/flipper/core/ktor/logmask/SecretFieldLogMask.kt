package net.flipper.core.ktor.logmask

internal class SecretFieldLogMask : LogMask {
    override fun mask(message: String): String {
        return SECRET_FIELD_REGEX.replace(message) { match ->
            match.groupValues[1] + MASKED_VALUE + match.groupValues[2]
        }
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
        private val SECRET_FIELD_REGEX = Regex(
            pattern = """(\x22(?:${SECRET_FIELD_NAMES.joinToString("|")})\x22\s*:\s*\x22)(?:\\.|[^\x22\\])*(\x22)""",
            option = RegexOption.IGNORE_CASE
        )
        private const val MASKED_VALUE = "***"
    }
}
