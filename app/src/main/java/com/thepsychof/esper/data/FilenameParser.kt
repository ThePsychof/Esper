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
    private val yearMarker = Regex("""(?:^|[ (])(18\d{2}|19\d{2}|20\d{2}|21\d{2})(?=$|[ )])""")
    private val separators = Regex("""[._]+""")
    private val bracketed = Regex("""\[[^\]]*]|\{[^}]*\}""")
    private val website = Regex("""(?i)\bwww\.[a-z0-9-]+\.[a-z]{2,4}\b""")
    private val releaseTag = Regex(
        """(?i)\b(480p|576p|720p|1080p|1440p|2160p|4k|uhd|blu ?ray|brrip|bdrip|bdremux|remux|""" +
            """web ?dl|web ?rip|hdrip|dvdrip|dvdscr|hdtv|hdcam|x26[45]|h ?26[45]|hevc|xvid|""" +
            """10bit|hdr10|aac|ddp?5|dts|soft ?sub|hard ?sub|dubbed)\b""",
    )

    fun parse(fileName: String): FilenameParseResult {
        val rawName = fileName.substringAfterLast('/').substringBeforeLast('.', fileName)
        val baseName = website.replace(bracketed.replace(rawName, " "), " ")
            .trim(' ', '.', '_', '-')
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

        val spaced = normalizeTitle(baseName)
        val tag = releaseTag.find(spaced)?.takeIf { it.range.first > 0 }
        val head = if (tag != null) spaced.substring(0, tag.range.first) else spaced

        val maxYear = java.time.Year.now().value + 2
        val yearMatch = yearMarker.findAll(head).lastOrNull {
            it.groupValues[1].toInt() in 1888..maxYear && it.range.first > 0
        }
        if (yearMatch != null) {
            val title = trimTitle(head.substring(0, yearMatch.range.first))
            if (title.isNotEmpty()) {
                return FilenameParseResult(
                    kind = MediaKind.MOVIE,
                    title = title,
                    year = yearMatch.groupValues[1].toInt(),
                    confidence = 0.82f,
                )
            }
        }

        val title = trimTitle(head)
        if (tag != null && title.isNotEmpty()) {
            return FilenameParseResult(MediaKind.MOVIE, title, confidence = 0.6f)
        }
        return FilenameParseResult(MediaKind.UNKNOWN, title.ifEmpty { null }, confidence = 0f)
    }

    private fun trimTitle(value: String): String = value.trim(' ', '(', ')')

    private fun normalizeTitle(value: String): String =
        separators.replace(value.replace('-', ' '), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
