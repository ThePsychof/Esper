package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilenameParserTest {
    @Test
    fun parsesExplicitSeasonEpisodeMarker() {
        val result = FilenameParser.parse("The.Office.S02E03.The.Dundies.mkv")

        assertEquals(MediaKind.TV_EPISODE, result.kind)
        assertEquals("The Office", result.title)
        assertEquals(2, result.season)
        assertEquals(3, result.episode)
        assertEquals(0.96f, result.confidence)
    }

    @Test
    fun parsesCompactSeasonEpisodeMarker() {
        val result = FilenameParser.parse("Show Name 1x02 - Pilot.mkv")

        assertEquals(MediaKind.TV_EPISODE, result.kind)
        assertEquals("Show Name", result.title)
        assertEquals(1, result.season)
        assertEquals(2, result.episode)
    }

    @Test
    fun parsesMovieYearWithoutAssumingAmbiguousNamesAreMovies() {
        val movie = FilenameParser.parse("Arrival (2016).mp4")
        val unknown = FilenameParser.parse("Holiday.Movie.mkv")

        assertEquals(MediaKind.MOVIE, movie.kind)
        assertEquals("Arrival", movie.title)
        assertEquals(2016, movie.year)
        assertEquals(MediaKind.UNKNOWN, unknown.kind)
        assertNull(unknown.title)
    }

    @Test
    fun rejectsImplausibleReleaseYears() {
        assertEquals(MediaKind.UNKNOWN, FilenameParser.parse("Film (1700).mkv").kind)
    }
}
