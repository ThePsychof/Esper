package com.thepsychof.esper.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class DiaryExportEntry(
    val title: String,
    val year: Int?,
    val watchedAt: Long,
)

object LetterboxdDiaryExport {
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun toCsv(entries: List<DiaryExportEntry>, zoneId: ZoneId = ZoneId.systemDefault()): String = buildString {
        appendLine("Name,Year,Watched Date")
        entries.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.watchedAt).atZone(zoneId).toLocalDate().format(dateFormatter)
            append(csv(entry.title)).append(',')
            append(entry.year?.toString().orEmpty()).append(',')
            appendLine(csv(date))
        }
    }

    private fun csv(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
}

class DiaryExportRepository(private val database: EsperDatabase) {
    suspend fun csv(): String {
        // WatchEvent is the canonical record. Use its most recent timestamp per file.
        val watchEventTimestampByFile: Map<Long, Long> =
            database.watchEventDao().getAll()
                .groupBy { it.mediaFileId }
                .mapValues { (_, events) ->
                    events.maxOf { it.watchedAtUtcMs ?: it.createdAt }
                }

        // Fallback: PlaybackStatus for files that pre-date the WatchEvent table
        // (migration 6->7) or whose events were manually cleared.
        val statusFallbackByFile: Map<Long, Long> =
            database.playbackStatusDao().getAll()
                .filter { it.isWatched }
                .associate { it.mediaFileId to it.updatedAt }

        val available = database.mediaFileDao().getAvailable().associateBy { it.id }
        val entries = database.movieDao().getAll().mapNotNull { movie ->
            if (movie.mediaFileId !in available) return@mapNotNull null
            val watchedAt = watchEventTimestampByFile[movie.mediaFileId]
                ?: statusFallbackByFile[movie.mediaFileId]
                ?: return@mapNotNull null
            DiaryExportEntry(movie.title, movie.year, watchedAt)
        }.sortedBy { it.watchedAt }
        return LetterboxdDiaryExport.toCsv(entries)
    }
}
