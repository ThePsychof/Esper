package com.thepsychof.esper.ui

internal data class TimedSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

internal object SubtitleTiming {
    fun parse(text: String): List<TimedSubtitleCue> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').lines()
        val cues = mutableListOf<TimedSubtitleCue>()
        var index = 0
        while (index < lines.size) {
            val arrow = lines[index].indexOf("-->")
            if (arrow < 0) {
                index++
                continue
            }

            val start = timestampMillis(lines[index].substring(0, arrow).trim())
            val endToken = lines[index].substring(arrow + 3).trim()
                .substringBefore(' ')
                .substringBefore('\t')
            val end = timestampMillis(endToken)
            if (start == null || end == null || end <= start) {
                index++
                continue
            }

            index++
            val textLines = mutableListOf<String>()
            while (index < lines.size && lines[index].isNotBlank()) {
                textLines += lines[index]
                index++
            }
            val cueText = textLines.joinToString("\n")
                .replace(Regex("<[^>]*>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .trim()
            if (cueText.isNotBlank()) cues += TimedSubtitleCue(start, end, cueText)
        }
        return cues.sortedBy(TimedSubtitleCue::startMs)
    }

    fun textAt(cues: List<TimedSubtitleCue>, positionMs: Long, offsetMs: Int): String? {
        val subtitlePosition = positionMs - offsetMs
        if (subtitlePosition < 0) return null
        return cues.asSequence()
            .filter { subtitlePosition >= it.startMs && subtitlePosition < it.endMs }
            .map { it.text }
            .distinct()
            .joinToString("\n")
            .takeIf(String::isNotBlank)
    }

    private fun timestampMillis(timestamp: String): Long? {
        val parts = timestamp.replace(',', '.').split(':')
        if (parts.size !in 2..3) return null
        val timeParts = parts.last().split('.')
        if (timeParts.size != 2 || timeParts[1].length != 3) return null
        val hours = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        val minutes = parts[if (parts.size == 3) 1 else 0].toLongOrNull() ?: return null
        val seconds = timeParts[0].toLongOrNull() ?: return null
        val millis = timeParts[1].toLongOrNull() ?: return null
        if (minutes > 59 || seconds > 59 || millis > 999) return null
        return hours * 3_600_000 + minutes * 60_000 + seconds * 1_000 + millis
    }

}
