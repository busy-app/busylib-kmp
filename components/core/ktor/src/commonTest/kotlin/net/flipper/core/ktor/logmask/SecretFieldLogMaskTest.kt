@file:Suppress("FunctionNaming")

package net.flipper.core.ktor.logmask

import kotlin.test.Test
import kotlin.test.assertEquals

class SecretFieldLogMaskTest {
    private val secretFieldLogMask = SecretFieldLogMask()

    @Test
    fun GIVEN_pretty_printed_json_body_WHEN_masked_THEN_only_password_value_is_replaced() {
        val message = """
            BODY START
            {
                "ssid": "Home",
                "password": "secret",
                "security": "WPA2"
            }
            BODY END
        """.trimIndent()

        val masked = secretFieldLogMask.mask(message)

        assertEquals(
            """
                BODY START
                {
                    "ssid": "Home",
                    "password": "***",
                    "security": "WPA2"
                }
                BODY END
            """.trimIndent(),
            masked
        )
    }

    @Test
    fun GIVEN_password_with_escaped_quote_WHEN_masked_THEN_whole_value_is_replaced() {
        val message = """{"password": "pa\"ss\\word", "ssid": "Home"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals("""{"password": "***", "ssid": "Home"}""", masked)
    }

    @Test
    fun GIVEN_upper_case_key_and_compact_json_WHEN_masked_THEN_password_value_is_replaced() {
        val message = """{"PASSWORD":"secret"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals("""{"PASSWORD":"***"}""", masked)
    }

    @Test
    fun GIVEN_message_without_password_WHEN_masked_THEN_message_is_unchanged() {
        val message = """{"ssid": "Home", "security": "WPA2"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals(message, masked)
    }

    @Test
    fun GIVEN_tokens_response_body_WHEN_masked_THEN_access_and_refresh_tokens_are_replaced() {
        val message = """
            BODY START
            {
                "success": {
                    "access_token": "access-secret",
                    "refresh_token": "refresh-secret",
                    "expires_in": 3600
                }
            }
            BODY END
        """.trimIndent()

        val masked = secretFieldLogMask.mask(message)

        assertEquals(
            """
                BODY START
                {
                    "success": {
                        "access_token": "***",
                        "refresh_token": "***",
                        "expires_in": 3600
                    }
                }
                BODY END
            """.trimIndent(),
            masked
        )
    }

    @Test
    fun GIVEN_websocket_authorization_frame_WHEN_masked_THEN_token_is_replaced() {
        val message = """{"token":"ws-secret"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals("""{"token":"***"}""", masked)
    }

    @Test
    fun GIVEN_auth_code_exchange_request_WHEN_masked_THEN_code_and_verifier_are_replaced_but_challenge_stays() {
        val message = """{"auth_code": "code-secret", "code_verifier": "verifier-secret", "code_challenge": "public"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals(
            """{"auth_code": "***", "code_verifier": "***", "code_challenge": "public"}""",
            masked
        )
    }

    @Test
    fun GIVEN_very_long_tokens_WHEN_masked_THEN_tokens_are_replaced() {
        val token = "a\\\"".repeat(LONG_TOKEN_REPEAT)
        val message = """{"access_token":"$token","refresh_token":"$token","expires_in":3600}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals("""{"access_token":"***","refresh_token":"***","expires_in":3600}""", masked)
    }

    @Test
    fun GIVEN_unterminated_secret_value_WHEN_masked_THEN_message_is_unchanged() {
        val message = """{"token":"abc\""""

        val masked = secretFieldLogMask.mask(message)

        assertEquals(message, masked)
    }

    @Test
    fun GIVEN_empty_secret_followed_by_secret_WHEN_masked_THEN_both_are_replaced() {
        val message = """{"token":"","password":"p"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals("""{"token":"***","password":"***"}""", masked)
    }

    @Test
    fun GIVEN_fields_that_only_start_with_token_WHEN_masked_THEN_they_are_unchanged() {
        val message = """{"token_type": "Bearer", "tokens": "two"}"""

        val masked = secretFieldLogMask.mask(message)

        assertEquals(message, masked)
    }

    private companion object {
        const val LONG_TOKEN_REPEAT = 100_000
    }
}
