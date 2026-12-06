package com.thepsychof.esper.data

enum class MediaKind {
    MOVIE,
    TV_EPISODE,
    UNKNOWN,
}

data class FilenameParseResult(
    val kind: MediaKind,
    val title: String?,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val additionalEpisodes: List<Int> = emptyList(),
    val confidence: Float,
)

/**
 * Deliberately recognizes only explicit season/episode markers or a plausible
 * release year. Ambiguous names remain unclassified for later user correction.
 */
object FilenameParser {
    private val tvMarkers = listOf(
        Regex("""^(.*?)[ ._-]+[Ss](\d{1,2})[ ._-]*[Ee](\d{1,3})((?:[Ee]\d{1,3})*)(?:\b|[ ._-])"""),
        Regex("""^(.*?)\b(\d{1,2})[xX](\d{1,3})((?:[xX]\d{1,3})*)(?:\b|[ ._-])"""),
    )
    private val additionalEpisodeMarker = Regex("""[EeXx](\d{1,3})""")
    private val yearMarker = Regex("""(?:^|[ ._(])(18\d{2}|19\d{2}|20\d{2}|21\d{2})(?=$|[ ._)])""")
    private val separators = Regex("""[._]+""")

    fun parse(fileName: String): FilenameParseResult {
        val baseName = fileName.substringAfterLast('/').substringBeforeLast('.', fileName).trim()
        for (marker in tvMarkers) {
            val match = marker.find(baseName) ?: continue
            val title = normalizeTitle(match.groupValues[1])
            val season = match.groupValues[2].toIntOrNull()
            val episode = match.groupValues[3].toIntOrNull()
            if (title.isNotEmpty() && season != null && episode != null) {
                val additionalEpisodes = additionalEpisodeMarker.findAll(match.groupValues[4])
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .distinct()
                return FilenameParseResult(
                    kind = MediaKind.TV_EPISODE,
                    title = title,
                    season = season,
                    episode = episode,
                    additionalEpisodes = additionalEpisodes.toList(),
                    confidence = 0.96f,
                )
            }
        }

        val yearMatch = yearMarker.find(baseName)
        if (yearMatch != null) {
            val year = yearMatch.groupValues[1].toIntOrNull()
            val title = normalizeTitle(baseName.substring(0, yearMatch.range.first))
            if (year != null && year in 1888..(java.time.Year.now().value + 2) && title.isNotEmpty()) {
                return FilenameParseResult(
                    kind = MediaKind.MOVIE,
                    title = title,
                    year = year,
                    confidence = 0.82f,
                )
            }
        }
        return FilenameParseResult(MediaKind.UNKNOWN, null, confidence = 0f)
    }

    private fun normalizeTitle(value: String): String =
        separators.replace(value.replace('-', ' ').replace('_', ' '), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
