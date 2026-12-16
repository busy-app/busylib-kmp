@file:Suppress("FunctionNaming")

package net.flipper.bridge.connection.feature.firmwareupdate.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemVerTest {

    private fun parse(raw: String): SemVer {
        return assertNotNull(SemVer.fromString(raw), "'$raw' must be parsed")
    }

    private fun assertOrdered(smaller: String, larger: String) {
        val smallerVersion = parse(smaller)
        val largerVersion = parse(larger)
        assertTrue(smallerVersion < largerVersion, "$smaller must be less than $larger")
        assertTrue(largerVersion > smallerVersion, "$larger must be greater than $smaller")
        assertTrue(smallerVersion.compareTo(largerVersion) < 0, "$smaller compareTo $larger must be negative")
        assertTrue(largerVersion.compareTo(smallerVersion) > 0, "$larger compareTo $smaller must be positive")
    }

    private fun assertSameOrder(first: String, second: String) {
        val firstVersion = parse(first)
        val secondVersion = parse(second)
        assertEquals(0, firstVersion.compareTo(secondVersion), "$first compareTo $second must be zero")
        assertEquals(0, secondVersion.compareTo(firstVersion), "$second compareTo $first must be zero")
    }

    private fun assertNotParsed(raw: String) {
        assertNull(SemVer.fromString(raw), "'$raw' must not be parsed")
    }

    @Test
    fun GIVEN_two_part_version_WHEN_parsed_THEN_patch_and_additional_are_absent() {
        assertEquals(SemVer(majorVersion = 1, minorVersion = 2), SemVer.fromString("1.2"))
    }

    @Test
    fun GIVEN_three_part_version_WHEN_parsed_THEN_additional_is_absent() {
        assertEquals(SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3), SemVer.fromString("1.2.3"))
    }

    @Test
    fun GIVEN_four_part_version_WHEN_parsed_THEN_all_parts_are_set() {
        assertEquals(
            SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3, additionalVersion = 4),
            SemVer.fromString("1.2.3.4")
        )
    }

    @Test
    fun GIVEN_multi_digit_parts_WHEN_parsed_THEN_parts_are_read_as_numbers() {
        assertEquals(
            SemVer(majorVersion = 10, minorVersion = 20, patchVersion = 30, additionalVersion = 40),
            SemVer.fromString("10.20.30.40")
        )
    }

    @Test
    fun GIVEN_zero_versions_WHEN_parsed_THEN_zero_is_a_valid_part() {
        assertEquals(SemVer(majorVersion = 0, minorVersion = 0), SemVer.fromString("0.0"))
        assertEquals(SemVer(majorVersion = 0, minorVersion = 0, patchVersion = 0), SemVer.fromString("0.0.0"))
        assertEquals(
            SemVer(majorVersion = 0, minorVersion = 0, patchVersion = 0, additionalVersion = 0),
            SemVer.fromString("0.0.0.0")
        )
    }

    @Test
    fun GIVEN_max_int_parts_WHEN_parsed_THEN_version_is_parsed() {
        assertEquals(
            SemVer(
                majorVersion = Int.MAX_VALUE,
                minorVersion = Int.MAX_VALUE,
                patchVersion = Int.MAX_VALUE,
                additionalVersion = Int.MAX_VALUE
            ),
            SemVer.fromString("2147483647.2147483647.2147483647.2147483647")
        )
    }

    @Test
    fun GIVEN_release_version_WHEN_parsed_THEN_it_is_not_a_release_candidate() {
        listOf("1.2", "1.2.3", "1.2.3.4").forEach { raw ->
            assertEquals(false, parse(raw).isReleaseCandidate, "$raw must not be a release candidate")
        }
    }

    @Test
    fun GIVEN_rc_suffix_WHEN_parsed_THEN_it_is_a_release_candidate_with_the_same_numbers() {
        assertEquals(SemVer(majorVersion = 1, minorVersion = 2, isReleaseCandidate = true), SemVer.fromString("1.2-rc"))
        assertEquals(
            SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3, isReleaseCandidate = true),
            SemVer.fromString("1.2.3-rc")
        )
        assertEquals(
            SemVer(
                majorVersion = 1,
                minorVersion = 2,
                patchVersion = 3,
                additionalVersion = 4,
                isReleaseCandidate = true
            ),
            SemVer.fromString("1.2.3.4-rc")
        )
    }

    @Test
    fun GIVEN_empty_or_structurally_broken_string_WHEN_parsed_THEN_returns_null() {
        listOf("", " ", ".", "..", "1", "1.", ".1", "1..2", "1.2.", "1.2..3", "1.2.3.", "..1.2")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_too_many_parts_WHEN_parsed_THEN_returns_null() {
        listOf("1.2.3.4.5", "1.2.3.4.5.6", "1.2.3.4.5-rc").forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_non_numeric_parts_WHEN_parsed_THEN_returns_null() {
        listOf("a.b", "1.b", "a.2", "1.2.x", "1.2.3.x", "1.2.3a", "1.2.3.4a", "1.5e3", "0x1.2", "1.2.3,4", "1,2")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_unsupported_prefix_or_suffix_WHEN_parsed_THEN_returns_null() {
        listOf(
            "v1.2.3",
            "V1.2.3",
            "1.2.3-beta",
            "1.2.3-alpha.1",
            "1.2.3+build",
            "1.2.3+build.5",
            "1.2.3-",
            "1.2.3-rc+build",
            "rc-1.2.3"
        ).forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_whitespace_around_or_inside_version_WHEN_parsed_THEN_returns_null() {
        listOf(" 1.2.3", "1.2.3 ", "1. 2.3", "1 .2.3", "1.2.3\n", "\t1.2.3", "1.2.3 -rc", "1.2.3-rc ", "1.2.3-rc\n")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_misplaced_rc_marker_WHEN_parsed_THEN_returns_null() {
        listOf(
            "-rc",
            "1-rc",
            ".-rc",
            "1.-rc",
            "1.2.-rc",
            "1.2.3-rc-rc",
            "1.2.3--rc",
            "1.2.3-rc-",
            "1.2-rc.3",
            "1.2.3-rc.4",
            "1.2-rc.3.4",
            "1.2.3-r",
            "1.2.3rc"
        ).forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_rc_marker_with_other_spelling_or_counter_WHEN_parsed_THEN_returns_null() {
        listOf("1.2.3-RC", "1.2.3-Rc", "1.2.3-rC", "1.2.3_rc", "1.2.3-rc1", "1.2.3-rc.1", "1.2.3-rc01")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_negative_part_WHEN_parsed_THEN_returns_null() {
        listOf("-1.2", "1.-2", "1.2.-3", "1.2.3.-4", "-1.-2", "1.-2-rc")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_explicit_plus_sign_WHEN_parsed_THEN_returns_null() {
        listOf("+1.2", "1.+2", "1.2.+3", "1.2.3.+4")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_part_over_int_range_WHEN_parsed_THEN_returns_null() {
        listOf(
            "2147483648.0",
            "1.2147483648",
            "1.2.2147483648",
            "1.2.3.2147483648",
            "99999999999999999999.0",
            "1.2.3.99999999999-rc"
        ).forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_non_ascii_digits_WHEN_parsed_THEN_returns_null() {
        listOf("١.٢", "1.٢.3", "１.２")
            .forEach(::assertNotParsed)
    }

    @Test
    fun GIVEN_canonical_version_strings_WHEN_parsed_and_printed_THEN_string_is_unchanged() {
        listOf(
            "0.0",
            "1.2",
            "1.2.3",
            "1.2.3.4",
            "10.20.30.40",
            "1.2-rc",
            "1.2.3-rc",
            "1.2.3.4-rc",
            "2147483647.2147483647"
        ).forEach { raw ->
            assertEquals(raw, parse(raw).toString())
        }
    }

    @Test
    fun GIVEN_printed_version_WHEN_parsed_again_THEN_it_is_equal() {
        listOf(
            SemVer(majorVersion = 1, minorVersion = 2),
            SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3),
            SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3, additionalVersion = 4),
            SemVer(majorVersion = 1, minorVersion = 2, isReleaseCandidate = true),
            SemVer(majorVersion = 1, minorVersion = 2, patchVersion = 3, isReleaseCandidate = true),
            SemVer(
                majorVersion = 1,
                minorVersion = 2,
                patchVersion = 3,
                additionalVersion = 4,
                isReleaseCandidate = true
            )
        ).forEach { version ->
            assertEquals(version, SemVer.fromString(version.toString()))
        }
    }

    @Test
    fun GIVEN_versions_differing_in_one_part_WHEN_compared_THEN_the_greater_part_wins() {
        assertOrdered("1.2.3.4", "2.2.3.4")
        assertOrdered("1.2.3.4", "1.3.3.4")
        assertOrdered("1.2.3.4", "1.2.4.4")
        assertOrdered("1.2.3.4", "1.2.3.5")
    }

    @Test
    fun GIVEN_numbers_with_different_digit_count_WHEN_compared_THEN_compared_as_numbers_not_text() {
        assertOrdered("9.0", "10.0")
        assertOrdered("1.9", "1.10")
        assertOrdered("1.2.9", "1.2.10")
        assertOrdered("1.2.3.9", "1.2.3.10")
        assertOrdered("1.2.99", "1.2.100")
    }

    @Test
    fun GIVEN_more_significant_part_greater_WHEN_compared_THEN_less_significant_parts_are_ignored() {
        assertOrdered("1.99.99.99", "2.0.0.0")
        assertOrdered("1.2.99.99", "1.3.0.0")
        assertOrdered("1.2.3.99", "1.2.4.0")
        assertOrdered("1.99.99", "2.0")
        assertOrdered("1.2.99", "1.3")
    }

    @Test
    fun GIVEN_part_equal_to_int_max_WHEN_compared_THEN_no_overflow_happens() {
        assertOrdered("2147483646.0", "2147483647.0")
        assertOrdered("0.0", "2147483647.0")
        assertOrdered("1.0", "1.2147483647")
        assertOrdered("1.0.0", "1.0.2147483647")
        assertOrdered("1.0.0.0", "1.0.0.2147483647")
        assertOrdered("2147483647.0", "2147483647.1")
    }

    @Test
    fun GIVEN_identical_versions_WHEN_compared_THEN_they_are_the_same_order() {
        listOf("0.0", "1.2", "1.2.3", "1.2.3.4", "1.2-rc", "1.2.3-rc", "1.2.3.4-rc").forEach { raw ->
            assertSameOrder(raw, raw)
        }
    }

    @Test
    fun GIVEN_missing_trailing_parts_WHEN_compared_THEN_they_count_as_zero() {
        assertSameOrder("1.2", "1.2.0")
        assertSameOrder("1.2", "1.2.0.0")
        assertSameOrder("1.2.0", "1.2.0.0")
        assertSameOrder("1.2.3", "1.2.3.0")
        assertSameOrder("0.0", "0.0.0.0")
    }

    @Test
    fun GIVEN_missing_trailing_parts_WHEN_other_has_nonzero_part_THEN_other_is_greater() {
        assertOrdered("1.2", "1.2.1")
        assertOrdered("1.2", "1.2.0.1")
        assertOrdered("1.2.0", "1.2.0.1")
        assertOrdered("1.2.3", "1.2.3.1")
        assertOrdered("1.2.3", "1.2.4")
    }

    @Test
    fun GIVEN_two_part_installed_and_three_part_available_WHEN_compared_THEN_available_is_greater() {
        assertOrdered("1.2", "1.2.5")
        assertOrdered("1.2", "1.3.0")
    }

    @Test
    fun GIVEN_release_candidate_and_same_release_WHEN_compared_THEN_release_candidate_is_less() {
        assertOrdered("1.2-rc", "1.2")
        assertOrdered("1.2.3-rc", "1.2.3")
        assertOrdered("1.2.3.4-rc", "1.2.3.4")
    }

    @Test
    fun GIVEN_release_candidate_and_release_with_padded_zero_parts_WHEN_compared_THEN_release_candidate_is_less() {
        assertOrdered("1.2-rc", "1.2.0")
        assertOrdered("1.2.0-rc", "1.2")
        assertOrdered("1.2.3-rc", "1.2.3.0")
        assertOrdered("1.2.0-rc", "1.2.0.0")
    }

    @Test
    fun GIVEN_two_release_candidates_with_same_numbers_WHEN_compared_THEN_they_are_the_same_order() {
        assertSameOrder("1.2.3-rc", "1.2.3-rc")
        assertSameOrder("1.2-rc", "1.2.0-rc")
        assertSameOrder("1.2.3-rc", "1.2.3.0-rc")
    }

    @Test
    fun GIVEN_two_release_candidates_with_different_numbers_WHEN_compared_THEN_compared_by_numbers() {
        assertOrdered("1.2.3-rc", "1.2.4-rc")
        assertOrdered("1.2.9-rc", "1.2.10-rc")
        assertOrdered("1.2.3-rc", "1.3.0-rc")
        assertOrdered("1.9.9-rc", "2.0.0-rc")
        assertOrdered("1.2.3-rc", "1.2.3.1-rc")
        assertOrdered("1.2-rc", "1.2.1-rc")
    }

    @Test
    fun GIVEN_release_candidate_of_older_numbers_and_newer_release_WHEN_compared_THEN_release_is_greater() {
        assertOrdered("1.2.3-rc", "1.2.4")
        assertOrdered("1.2.3-rc", "1.3.0")
        assertOrdered("1.2.3-rc", "2.0.0")
        assertOrdered("1.2.3-rc", "1.2.3.1")
    }

    @Test
    fun GIVEN_release_candidate_of_newer_numbers_and_older_release_WHEN_compared_THEN_release_candidate_is_greater() {
        assertOrdered("1.2.2", "1.2.3-rc")
        assertOrdered("1.1.9", "1.2.0-rc")
        assertOrdered("1.9.9", "2.0.0-rc")
        assertOrdered("1.2.3", "1.2.3.1-rc")
        assertOrdered("1.2.3", "1.2.4-rc")
    }

    @Test
    fun GIVEN_two_part_release_and_three_part_release_candidate_WHEN_compared_THEN_numbers_decide_first() {
        assertOrdered("1.2", "1.2.1-rc")
        assertOrdered("1.2.3-rc", "1.3")
        assertOrdered("1.1", "1.2.0-rc")
    }

    @Test
    fun GIVEN_release_candidate_of_next_version_WHEN_compared_THEN_it_is_between_previous_and_next_release() {
        assertOrdered("1.2.2", "1.2.3-rc")
        assertOrdered("1.2.3-rc", "1.2.3")
        assertOrdered("1.2.3", "1.2.4-rc")
        assertOrdered("1.2.4-rc", "1.2.4")
    }

    @Test
    fun GIVEN_versions_of_mixed_lengths_WHEN_sorted_THEN_order_is_by_release_numbers_then_rc_flag() {
        val expected = listOf(
            "0.9",
            "1.0-rc",
            "1.0",
            "1.0.0.1-rc",
            "1.0.0.1",
            "1.0.1-rc",
            "1.0.1",
            "1.1-rc",
            "1.1",
            "1.1.0.5",
            "1.1.1-rc",
            "1.1.1",
            "1.2.3-rc",
            "1.2.3",
            "1.2.3.4-rc",
            "1.2.3.4",
            "1.10-rc",
            "1.10",
            "2.0-rc",
            "2.0"
        )
        val expectedVersions = expected.map(::parse)

        assertEquals(expectedVersions, expectedVersions.reversed().sorted())
        assertEquals(expectedVersions, (expectedVersions.drop(7) + expectedVersions.take(7)).sorted())
        assertEquals(expectedVersions.reversed(), expectedVersions.sortedDescending())
    }

    @Test
    fun GIVEN_versions_of_mixed_lengths_WHEN_max_is_taken_THEN_the_newest_is_returned() {
        val versions = listOf("1.2", "1.2.3-rc", "1.2.3", "1.2.4-rc", "1.1.9.9").map(::parse)

        assertEquals(parse("1.2.4-rc"), versions.max())
        assertEquals(parse("1.1.9.9"), versions.min())
    }

    @Test
    fun GIVEN_any_sample_versions_WHEN_compared_THEN_order_is_reflexive_and_antisymmetric() {
        val versions = sampleVersions().map(::parse)

        versions.forEach { version ->
            assertEquals(0, version.compareTo(version), "$version must equal itself")
        }
        versions.forEach { first ->
            versions.forEach { second ->
                assertEquals(
                    first.compareTo(second).coerceIn(-1, 1),
                    -second.compareTo(first).coerceIn(-1, 1),
                    "$first vs $second must be antisymmetric"
                )
            }
        }
    }

    @Test
    fun GIVEN_any_sample_versions_WHEN_compared_THEN_order_is_transitive() {
        val versions = sampleVersions().map(::parse)

        versions.forEach { first ->
            versions.forEach { second ->
                versions.forEach { third ->
                    if (first <= second && second <= third) {
                        assertTrue(first <= third, "$first <= $second <= $third must imply $first <= $third")
                    }
                }
            }
        }
    }

    @Test
    fun GIVEN_any_sample_versions_WHEN_compared_THEN_equal_order_has_equal_relation_to_every_other_version() {
        val versions = sampleVersions().map(::parse)

        versions.forEach { first ->
            versions.forEach { second ->
                if (first.compareTo(second) != 0) return@forEach
                versions.forEach { other ->
                    assertEquals(
                        first.compareTo(other).coerceIn(-1, 1),
                        second.compareTo(other).coerceIn(-1, 1),
                        "$first and $second are equal, so they must compare the same to $other"
                    )
                }
            }
        }
    }

    @Test
    fun GIVEN_release_candidate_and_two_part_release_WHEN_compared_with_three_part_release_THEN_order_has_no_cycle() {
        val release = parse("1.2.3")
        val twoPartRelease = parse("1.2")
        val newerReleaseCandidate = parse("1.2.4-rc")

        assertTrue(newerReleaseCandidate > release)
        assertTrue(newerReleaseCandidate > twoPartRelease)
        assertTrue(release > parse("1.2.2"))
    }

    private fun sampleVersions(): List<String> {
        return listOf(
            "0.0",
            "0.9",
            "1.0-rc",
            "1.0",
            "1.0.0",
            "1.0.0-rc",
            "1.0.0.0",
            "1.0.0.1-rc",
            "1.0.0.1",
            "1.2",
            "1.2-rc",
            "1.2.0",
            "1.2.3-rc",
            "1.2.3",
            "1.2.3.0",
            "1.2.3.1-rc",
            "1.2.3.1",
            "1.2.4-rc",
            "1.2.4",
            "1.10",
            "2.0-rc",
            "2.0.0"
        )
    }
}
