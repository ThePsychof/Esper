package com.thepsychof.esper.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraktHistorySyncResponseTest {
    @Test
    fun acceptsOnlySingleConfirmedMovieAddsUpdatesOrExistingEntries() {
        val currentApiResponse = response(addedMovies = 1).apply { remove("existing") }
        assertEquals(
            TraktHistoryWriteResult.ADDED,
            parseHistoryWriteResponse(currentApiResponse, "movies"),
        )
        assertEquals(
            TraktHistoryWriteResult.UPDATED,
            parseHistoryWriteResponse(response(updatedMovies = 1), "movies"),
        )
        assertEquals(
            TraktHistoryWriteResult.EXISTING,
            parseHistoryWriteResponse(response(existingMovies = 1), "movies"),
        )
    }

    @Test
    fun rejectsUnmatchedArraysEvenWhenCountsClaimAnAdd() {
        val response = response(addedEpisodes = 1).put(
            "not_found",
            JSONObject()
                .put("shows", org.json.JSONArray())
                .put("seasons", org.json.JSONArray().put(JSONObject().put("number", 9)))
                .put("episodes", org.json.JSONArray()),
        )

        val error = runCatching { parseHistoryWriteResponse(response, "episodes") }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("season"))
    }

    @Test
    fun rejectsZeroOrAmbiguousConfirmationCounts() {
        assertTrue(
            runCatching { parseHistoryWriteResponse(response(), "movies") }.exceptionOrNull()
                is IllegalStateException,
        )
        assertTrue(
            runCatching { parseHistoryWriteResponse(response(addedMovies = 2), "movies") }.exceptionOrNull()
                is IllegalStateException,
        )
    }

    @Test
    fun movieAndEpisodePayloadsMatchTraktHistoryShapesAndRetainUtcPrecision() {
        val watchedAt = "2021-01-01T02:30:45.250Z"
        val moviePayload = JSONObject(
            TraktPayload.forItem(
                TraktHistoryItem(
                    localId = 10,
                    title = "Movie",
                    ids = TraktMovieIds(tmdbId = 123),
                    watchedAt = watchedAt,
                ),
            ),
        )
        val movie = moviePayload.getJSONArray("movies").getJSONObject(0)
        assertEquals(123, movie.getJSONObject("ids").getInt("tmdb"))
        assertEquals(watchedAt, movie.getString("watched_at"))
        assertFalse(moviePayload.has("shows"))

        val episodePayload = JSONObject(
            TraktPayload.forItem(
                TraktHistoryItem(
                    localId = 11,
                    title = "Show",
                    ids = TraktMovieIds(tmdbId = 456),
                    watchedAt = watchedAt,
                    episode = TraktEpisodeCoordinates(seasonNumber = 2, episodeNumber = 5),
                ),
            ),
        )
        val show = episodePayload.getJSONArray("shows").getJSONObject(0)
        val season = show.getJSONArray("seasons").getJSONObject(0)
        val episode = season.getJSONArray("episodes").getJSONObject(0)
        assertEquals(456, show.getJSONObject("ids").getInt("tmdb"))
        assertEquals(2, season.getInt("number"))
        assertEquals(5, episode.getInt("number"))
        assertEquals(watchedAt, episode.getString("watched_at"))
    }

    private fun response(
        addedMovies: Int = 0,
        updatedMovies: Int = 0,
        existingMovies: Int = 0,
        addedEpisodes: Int = 0,
    ) = JSONObject()
        .put("added", JSONObject().put("movies", addedMovies).put("episodes", addedEpisodes))
        .put("updated", JSONObject().put("movies", updatedMovies).put("episodes", 0))
        .put(
            "existing",
            JSONObject().put("movies", existingMovies).put("episodes", 0),
        )
        .put(
            "not_found",
            JSONObject()
                .put("movies", org.json.JSONArray())
                .put("shows", org.json.JSONArray())
                .put("seasons", org.json.JSONArray())
                .put("episodes", org.json.JSONArray()),
        )
}
