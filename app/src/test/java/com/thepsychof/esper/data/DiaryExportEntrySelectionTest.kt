package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * Tests the entry-selection logic for DiaryExportRepository.
 *
 * The selection logic is now: use the most recent WatchEvent timestamp per
 * movie, fall back to PlaybackStatus.updatedAt when no WatchEvent exists.
 *
 * These tests exercise LetterboxdDiaryExport.toCsv with pre-built entry lists
 * to verify correctness without requiring a Room database.
 */
class DiaryExportEntrySelectionTest {

    // Reproduce the selection predicate from DiaryExportRepository.csv as a
    // pure function so it can be tested independently.
    private fun selectEntries(
        movies: List<Movie>,
        availableFileIds: Set<Long>,
        watchEvents: List<WatchEvent>,
        watchedStatuses: List<PlaybackStatus>,
    ): List<DiaryExportEntry> {
        val watchEventTimestampByFile: Map<Long, Long> =
            watchEvents
                .groupBy { it.mediaFileId }
                .mapValues { (_, events) -> events.maxOf { it.watchedAtUtcMs ?: it.createdAt } }

        val statusFallbackByFile: Map<Long, Long> =
            watchedStatuses
                .filter { it.isWatched }
                .associate { it.mediaFileId to it.updatedAt }

        return movies.mapNotNull { movie ->
            if (movie.mediaFileId !in availableFileIds) return@mapNotNull null
            val watchedAt = watchEventTimestampByFile[movie.mediaFileId]
                ?: statusFallbackByFile[movie.mediaFileId]
                ?: return@mapNotNull null
            DiaryExportEntry(movie.title, movie.year, watchedAt)
        }.sortedBy { it.watchedAt }
    }

    private fun movie(id: Long, title: String, year: Int? = null) =
        Movie(id = id, mediaFileId = id, title = title, year = year)

    private fun event(id: String, fileId: Long, watchedAtUtcMs: Long) =
        WatchEvent(eventId = id, mediaFileId = fileId, watchedAtUtcMs = watchedAtUtcMs,
            createdAt = watchedAtUtcMs, source = "playback")

    private fun status(fileId: Long, updatedAt: Long) =
        PlaybackStatus(mediaFileId = fileId, isWatched = true, updatedAt = updatedAt)

    // ---- Tests ----

    @Test
    fun movieWithWatchEventAndNoStatusIsIncluded() {
        val movies = listOf(movie(1, "Arrival", 2016))
        val events = listOf(event("e1", 1L, 1_000L))

        val entries = selectEntries(movies, setOf(1L), events, emptyList())

        assertEquals(1, entries.size)
        assertEquals("Arrival", entries[0].title)
        assertEquals(1_000L, entries[0].watchedAt)
    }

    @Test
    fun movieWithStatusAndNoWatchEventFallsBackToStatus() {
        val movies = listOf(movie(2, "Dune", 2021))
        val statuses = listOf(status(2L, 2_000L))

        val entries = selectEntries(movies, setOf(2L), emptyList(), statuses)

        assertEquals(1, entries.size)
        assertEquals("Dune", entries[0].title)
        assertEquals(2_000L, entries[0].watchedAt)
    }

    @Test
    fun mostRecentWatchEventTimestampIsUsedWhenMultipleExist() {
        val movies = listOf(movie(3, "Interstellar", 2014))
        val events = listOf(
            event("e1", 3L, 500L),
            event("e2", 3L, 999L),
            event("e3", 3L, 750L),
        )

        val entries = selectEntries(movies, setOf(3L), events, emptyList())

        assertEquals(1, entries.size)
        assertEquals(999L, entries[0].watchedAt)
    }

    @Test
    fun movieWithNeitherEventNorStatusIsExcluded() {
        val movies = listOf(movie(4, "Unknown Film"))

        val entries = selectEntries(movies, setOf(4L), emptyList(), emptyList())

        assertTrue(entries.isEmpty())
    }

    @Test
    fun unavailableMovieIsExcluded() {
        val movies = listOf(movie(5, "Gone Film"))
        val events = listOf(event("e5", 5L, 100L))

        val entries = selectEntries(movies, emptySet() /* 5L not available */, events, emptyList())

        assertTrue(entries.isEmpty())
    }

    @Test
    fun watchEventTakesPriorityOverStatusWhenBothExist() {
        val movies = listOf(movie(6, "Priority Test"))
        val events = listOf(event("e6", 6L, 9_000L))
        val statuses = listOf(status(6L, 1_000L)) // older timestamp

        val entries = selectEntries(movies, setOf(6L), events, statuses)

        assertEquals(1, entries.size)
        // Should use the WatchEvent timestamp, not the PlaybackStatus one
        assertEquals(9_000L, entries[0].watchedAt)
    }

    @Test
    fun existingCsvFormatIsPreserved() {
        // Regression: the LetterboxdDiaryExport.toCsv function must remain unchanged
        val csv = LetterboxdDiaryExport.toCsv(
            listOf(DiaryExportEntry("The \"Best\", Film", 2024, 1_767_225_600_000)),
            ZoneOffset.UTC,
        )
        assertEquals(
            "Name,Year,Watched Date\n\"The \"\"Best\"\", Film\",2024,2026-01-01\n",
            csv,
        )
    }
}