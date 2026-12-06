package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataIdentificationTest {
    @Test
    fun normalizedExactTitleCanBeMatchedAutomatically() {
        val result = matchTmdbCandidate(
            title = "Amélie",
            year = 2001,
            candidates = listOf(candidate(1, "Amelie", 2001)),
        )

        assertEquals(1, result.candidate?.id)
        assertFalse(result.ambiguous)
    }

    @Test
    fun releaseYearDisambiguatesAnExactTitle() {
        val result = matchTmdbCandidate(
            title = "Dune",
            year = 2021,
            candidates = listOf(candidate(1, "Dune", 1984), candidate(2, "Dune", 2021)),
        )

        assertEquals(2, result.candidate?.id)
        assertFalse(result.ambiguous)
    }

    @Test
    fun sameTitleWithoutAUniqueYearRequiresManualReview() {
        val result = matchTmdbCandidate(
            title = "Dune",
            year = null,
            candidates = listOf(candidate(1, "Dune", 1984), candidate(2, "Dune", 2021)),
        )

        assertNull(result.candidate)
        assertTrue(result.ambiguous)
    }

    @Test
    fun nonExactCandidatesAreNeverAppliedAutomatically() {
        val result = matchTmdbCandidate(
            title = "The Dune",
            year = 2021,
            candidates = listOf(candidate(1, "Dune", 2021)),
        )

        assertNull(result.candidate)
        assertTrue(result.ambiguous)
    }

    @Test
    fun emptySearchResultsStayUnidentifiedWithoutBeingAmbiguous() {
        val result = matchTmdbCandidate(title = "Unknown", year = null, candidates = emptyList())

        assertNull(result.candidate)
        assertFalse(result.ambiguous)
    }

    @Test
    fun manuallyCorrectedFilesAreExcludedFromAutomaticMetadataIdentification() {
        val files = listOf(mediaFile(1, locked = false), mediaFile(2, locked = true))

        assertEquals(setOf(1L), automaticIdentificationFileIds(files))
    }

    private fun mediaFile(id: Long, locked: Boolean) = MediaFile(
        id = id,
        folderId = 1,
        contentUri = "content://media/$id",
        displayName = "Example.$id.mkv",
        mimeType = "video/x-matroska",
        sizeBytes = 1,
        lastModified = 1,
        lastSeenScanId = "scan",
        identificationLocked = locked,
    )

    private fun candidate(id: Int, title: String, year: Int?) = TmdbCandidate(
        id = id,
        title = title,
        year = year,
        overview = null,
        posterPath = null,
        backdropPath = null,
        releaseDate = year?.let { "$it-01-01" },
    )
}
