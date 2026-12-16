package net.flipper.bridge.connection.feature.firmwareupdate.model

/**
 * @author <a href="https://github.com/flipperdevices/Flipper-Android-App/blob/1dab71479f900742432ad3c7749785aa35004059/components/core/data/src/commonMain/kotlin/com/flipperdevices/core/data/SemVer.kt#L3">Flipper</a>
 */
@Suppress("MaxLineLength")
internal data class SemVer(
    val majorVersion: Int,
    val minorVersion: Int,
    val patchVersion: Int? = null,
    val additionalVersion: Int? = null,
    val isReleaseCandidate: Boolean = false
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        val releaseComparison = compareReleaseNumbers(other)
        if (releaseComparison != 0) {
            return releaseComparison
        }
        return other.isReleaseCandidate.compareTo(isReleaseCandidate)
    }

    private fun compareReleaseNumbers(other: SemVer): Int {
        return compareValuesBy(
            this,
            other,
            SemVer::majorVersion,
            SemVer::minorVersion,
            { version -> version.patchVersion ?: 0 },
            { version -> version.additionalVersion ?: 0 }
        )
    }

    override fun toString(): String {
        val releaseNumbers = when {
            additionalVersion != null -> "$majorVersion.$minorVersion.$patchVersion.$additionalVersion"
            patchVersion != null -> "$majorVersion.$minorVersion.$patchVersion"
            else -> "$majorVersion.$minorVersion"
        }
        return if (isReleaseCandidate) "$releaseNumbers$RELEASE_CANDIDATE_SUFFIX" else releaseNumbers
    }

    companion object {
        private const val RELEASE_CANDIDATE_SUFFIX = "-rc"

        @Suppress("MagicNumber")
        fun fromString(version: String): SemVer? {
            val isReleaseCandidate = version.endsWith(RELEASE_CANDIDATE_SUFFIX)
            val versionParts = version.removeSuffix(RELEASE_CANDIDATE_SUFFIX).split(".")
            if (versionParts.size < 2 || versionParts.size > 4) {
                return null
            }
            val numbers = versionParts.map { part -> parseNumber(part) ?: return null }
            return SemVer(
                majorVersion = numbers[0],
                minorVersion = numbers[1],
                patchVersion = numbers.getOrNull(2),
                additionalVersion = numbers.getOrNull(3),
                isReleaseCandidate = isReleaseCandidate
            )
        }

        private fun parseNumber(part: String): Int? {
            if (part.isEmpty() || !part.all { char -> char in '0'..'9' }) {
                return null
            }
            return part.toIntOrNull()
        }
    }
}
