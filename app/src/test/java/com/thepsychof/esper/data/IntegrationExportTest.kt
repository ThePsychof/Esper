package com.thepsychof.esper.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class IntegrationExportTest {
    @Test
    fun traktMoviePayloadUsesAvailableIdsAndWatchTimestamp() {
        val payload = JSONObject(
            TraktPayload.forItem(
                TraktHistoryItem(
                    localId = 12,
                    title = "Fight Club",
                    ids = TraktMovieIds(tmdbId = 550, imdbId = "tt0137523", traktId = 123),
                    watchedAt = "2026-12-04T10:00:00Z",
                ),
            ),
        )

        val movie = payload.getJSONArray("movies").getJSONObject(0)
        val ids = movie.getJSONObject("ids")
        assertEquals(550, ids.getInt("tmdb"))
        assertEquals("tt0137523", ids.getString("imdb"))
        assertEquals(123, ids.getInt("trakt"))
        assertEquals(
            "2026-12-04T10:00:00.000Z",
            movie.getString("watched_at"),
        )
        assertFalse(payload.has("shows"))
    }

    @Test
    fun traktEpisodePayloadUsesShowAndEpisodeCoordinatesWithUtcPrecision() {
        val payload = JSONObject(
            TraktPayload.forItem(
                TraktHistoryItem(
                    localId = 21,
                    eventId = "watch-event-21",
                    title = "Example Show",
                    ids = TraktMovieIds(tmdbId = 42),
                    watchedAt = "2026-12-04T10:13:59Z",
                    episode = TraktEpisodeCoordinates(seasonNumber = 2, episodeNumber = 7),
                ),
            ),
        )

        val show = payload.getJSONArray("shows").getJSONObject(0)
        assertEquals(42, show.getJSONObject("ids").getInt("tmdb"))
        val season = show.getJSONArray("seasons").getJSONObject(0)
        assertEquals(2, season.getInt("number"))
        val episode = season.getJSONArray("episodes").getJSONObject(0)
        assertEquals(7, episode.getInt("number"))
        assertEquals("2026-12-04T10:13:59.000Z", episode.getString("watched_at"))
        assertFalse(payload.has("movies"))
    }

    @Test
    fun remoteHistoryMatchIsConsumedOnceForRepeatedWatchEvents() {
        val firstWatch = TraktHistoryItem(
            localId = 12,
            eventId = "watch-1",
            title = "Fight Club",
            ids = TraktMovieIds(tmdbId = 550),
            watchedAt = "2026-12-04T10:00:00Z",
        )
        val repeatedWatch = firstWatch.copy(eventId = "watch-2")
        val remoteHistory = mutableListOf(TraktRemoteHistoryEvent(firstWatch.remoteMatchKeys()))

        assertTrue(consumeRemoteMatch(remoteHistory, firstWatch))
        assertFalse(consumeRemoteMatch(remoteHistory, repeatedWatch))
    }

    @Test
    fun traktMovieIdentifiersRejectInvalidValuesAndMatchCaseInsensitiveImdb() {
        val ids = Movie(
            mediaFileId = 1,
            title = "Fight Club",
            tmdbId = 0,
            imdbId = " tt0137523 ",
            traktId = -1,
        ).traktIdentifiers()
        assertEquals(setOf("imdb:tt0137523"), ids.matchKeys())
        assertEquals(
            setOf("imdb:tt0137523"),
            TraktMovieIds(imdbId = "TT0137523").matchKeys(),
        )
    }

    @Test
    fun syncRecordsSkipOnlySuccessfullyDeliveredItems() {
        assertTrue(SyncRecordRules.shouldSkip(SyncRecord(1, "movie", "1", "trakt-history", "succeeded", 1)))
        assertFalse(SyncRecordRules.shouldSkip(SyncRecord(2, "movie", "2", "trakt-history", "failed", 1)))
        assertFalse(SyncRecordRules.shouldSkip(null))
    }

    @Test
    fun traktEligibilityRequiresACompletedStatusWithAValidTimestamp() {
        assertEquals(
            1_000L,
            TraktMovieCompletionRules.timestamp(
                PlaybackStatus(mediaFileId = 12, isWatched = true, updatedAt = 1_000),
                now = 1_000,
            ),
        )
        assertNull(
            TraktMovieCompletionRules.timestamp(
                PlaybackStatus(mediaFileId = 12, isWatched = false, updatedAt = 1_000),
                now = 1_000,
            ),
        )
        assertNull(
            TraktMovieCompletionRules.timestamp(
                PlaybackStatus(mediaFileId = 12, isWatched = true, updatedAt = 1_001),
                now = 1_000,
            ),
        )
    }

    @Test
    fun traktSyncRecordsAndTimestampsAreScopedToAccount() {
        assertEquals(
            "trakt-history-verified:account-a",
            TraktHistorySync.operationForAccount("account-a"),
        )
        assertEquals(
            "trakt-history-verified:account-b",
            TraktHistorySync.operationForAccount("account-b"),
        )
        assertFalse(
            TraktHistorySync.lastSyncPreferenceKey("account-a") ==
                TraktHistorySync.lastSyncPreferenceKey("account-b"),
        )
    }

    @Test
    fun traktMovieStatusDistinguishesFailedPendingAndUnidentified() {
        assertEquals(
            TraktMovieSyncState.NEEDS_IDENTIFICATION,
            TraktMovieSyncRules.state(null, hasIdentifier = false),
        )
        assertEquals(
            TraktMovieSyncState.PENDING,
            TraktMovieSyncRules.state(null, hasIdentifier = true),
        )
        assertEquals(
            TraktMovieSyncState.FAILED,
            TraktMovieSyncRules.state(
                SyncRecord(1, "movie", "12", "trakt-history", "failed", 1),
                hasIdentifier = true,
            ),
        )
        assertEquals(
            TraktMovieSyncState.NEEDS_IDENTIFICATION,
            TraktMovieSyncRules.state(
                SyncRecord(1, "movie", "12", "trakt-history", "failed", 1),
                hasIdentifier = false,
            ),
        )
        assertEquals(
            TraktMovieSyncState.SYNCED,
            TraktMovieSyncRules.state(
                SyncRecord(1, "movie", "12", "trakt-history", "succeeded", 1),
                hasIdentifier = true,
            ),
        )
        assertEquals(
            TraktEventSyncState.NEEDS_TIMESTAMP,
            TraktMovieSyncRules.state(null, hasIdentifier = true, hasTimestamp = false),
        )
    }

    @Test
    fun watchTimestampUsesUtcMillisecondPrecisionAndLocalZoneConversion() {
        assertEquals(
            "2026-12-04T10:13:59.999Z",
            WatchTimestamp.toTraktUtc(Instant.parse("2026-12-04T10:13:59.999Z").toEpochMilli()),
        )
        assertEquals(
            Instant.parse("2025-12-31T10:30:00Z").toEpochMilli(),
            WatchTimestamp.fromLocalDateTime(
                LocalDateTime.of(2026, 1, 1, 0, 30),
                ZoneId.of("Pacific/Kiritimati"),
            ),
        )
    }

    @Test
    fun watchTimestampResolvesDaylightSavingGapsAndOverlapsInDeviceZone() {
        val zone = ZoneId.of("America/New_York")

        assertEquals(
            Instant.parse("2024-03-10T07:30:00Z").toEpochMilli(),
            WatchTimestamp.fromLocalDateTime(LocalDateTime.of(2024, 3, 10, 2, 30), zone),
        )
        assertEquals(
            Instant.parse("2024-11-03T05:30:00Z").toEpochMilli(),
            WatchTimestamp.fromLocalDateTime(LocalDateTime.of(2024, 11, 3, 1, 30), zone),
        )
    }

    @Test
    fun tmdbPosterAndBackdropPathsBecomeImageUrls() {
        val candidate = TmdbCandidate(
            id = 1,
            title = "Example",
            year = 2026,
            overview = null,
            posterPath = "/poster.jpg",
            backdropPath = "/backdrop.jpg",
            releaseDate = "2026-01-01",
        )

        assertEquals("https://image.tmdb.org/t/p/w500/poster.jpg", candidate.posterUrl())
        assertEquals("https://image.tmdb.org/t/p/w780/backdrop.jpg", candidate.backdropUrl())
    }

    @Test
    fun diaryCsvEscapesTitlesAndUsesLocalDate() {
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
