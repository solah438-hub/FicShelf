package com.eclipsevault.ficshelf.update

internal data class ReleaseVersion(val major: Long, val minor: Long, val patch: Long) :
    Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion): Int =
        compareValuesBy(this, other, ReleaseVersion::major, ReleaseVersion::minor, ReleaseVersion::patch)

    companion object {
        private val stableTag = Regex("""v?(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?""")

        fun parse(tag: String): ReleaseVersion? {
            val match = stableTag.matchEntire(tag) ?: return null
            val major = match.groupValues[1].toLongOrNull() ?: return null
            val minor = match.groupValues[2].toLongOrNull() ?: return null
            val patch = match.groupValues[3].toLongOrNull() ?: return null
            return ReleaseVersion(major, minor, patch)
        }
    }
}
