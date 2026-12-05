package com.thepsychof.esper.data

internal data class UpdateVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<UpdateVersion> {
    override fun compareTo(other: UpdateVersion): Int {
        compareValuesBy(this, other, UpdateVersion::major, UpdateVersion::minor, UpdateVersion::patch)
            .takeIf { it != 0 }?.let { return it }
        if (preRelease == null) return if (other.preRelease == null) 0 else 1
        if (other.preRelease == null) return -1
        val left = preRelease.split(".")
        val right = other.preRelease.split(".")
        for (index in 0 until maxOf(left.size, right.size)) {
            if (index == left.size) return -1
            if (index == right.size) return 1
            val leftNumber = left[index].toLongOrNull()
            val rightNumber = right[index].toLongOrNull()
            val comparison = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> left[index].compareTo(right[index])
            }
            if (comparison != 0) return comparison
        }
        return 0
    }

    override fun toString(): String = "$major.$minor.$patch" + preRelease?.let { "-$it" }.orEmpty()

    fun versionCode(): Int {
        require(major in 0..999 && minor in 0..999 && patch in 0..999)
        val baseVersionCode = major * 1_000_000 + minor * 1_000 + patch
        return baseVersionCode * 2 - if (preRelease == null) 0 else 1
    }

    fun isNewerThan(installed: UpdateVersion, installedVersionCode: Int): Boolean =
        this > installed && versionCode() > installedVersionCode

    companion object {
        private val VERSION_PATTERN = Regex(
            """^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?$""",
        )

        fun parse(value: String): UpdateVersion? {
            val match = VERSION_PATTERN.matchEntire(value) ?: return null
            val parts = (1..3).map { match.groupValues[it].toIntOrNull() ?: return null }
            if (parts.any { it > 999 }) return null
            return UpdateVersion(parts[0], parts[1], parts[2], match.groupValues[4].takeIf(String::isNotEmpty))
        }

        fun fromTag(tag: String): UpdateVersion? =
            tag.takeIf { it.startsWith("v") }?.removePrefix("v")?.let(::parse)

        fun installed(versionName: String, versionCode: Int): UpdateVersion? {
            if (versionName == "0.1.0" && versionCode == 1) return UpdateVersion(0, 8, 0)
            return parse(versionName)
        }
    }
}
