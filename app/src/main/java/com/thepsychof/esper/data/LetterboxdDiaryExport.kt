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
        val statuses = database.playbackStatusDao().getAll().filter { it.isWatched }
            .associateBy { it.mediaFileId }
        val available = database.mediaFileDao().getAvailable().associateBy { it.id }
        val entries = database.movieDao().getAll().mapNotNull { movie ->
            val status = statuses[movie.mediaFileId] ?: return@mapNotNull null
            if (movie.mediaFileId !in available) return@mapNotNull null
            DiaryExportEntry(movie.title, movie.year, status.updatedAt)
        }.sortedBy { it.watchedAt }
        return LetterboxdDiaryExport.toCsv(entries)
    }
}
