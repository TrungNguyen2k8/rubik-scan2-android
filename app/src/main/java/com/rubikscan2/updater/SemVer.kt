package com.rubikscan2.updater

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int = when {
        major != other.major -> major.compareTo(other.major)
        minor != other.minor -> minor.compareTo(other.minor)
        else -> patch.compareTo(other.patch)
    }

    fun isNewerThan(current: SemVer): Boolean = compareTo(current) > 0

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val REGEX = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")

        fun parse(raw: String): SemVer? {
            val match = REGEX.matchEntire(raw.trim()) ?: return null
            return SemVer(
                major = match.groupValues[1].toIntOrNull() ?: return null,
                minor = match.groupValues[2].toIntOrNull() ?: return null,
                patch = match.groupValues[3].toIntOrNull() ?: return null,
            )
        }
    }
}
