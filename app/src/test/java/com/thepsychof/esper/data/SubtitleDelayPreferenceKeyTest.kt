package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleDelayPreferenceKeyTest {
    @Test
    fun usesStableMediaIdsAndKeepsTitlesSeparate() {
        val first = subtitleDelayPreferenceKey(41L, "content://movie-a")
        val second = subtitleDelayPreferenceKey(42L, "content://movie-a")

        assertNotEquals(first, second)
        assertEquals(first, subtitleDelayPreferenceKey(41L, "content://different-uri"))
    }

    @Test
    fun hashesUriWhenNoLibraryMediaIdExists() {
        val uri = "content://external/provider/subtitle-source"

        assertEquals(
            subtitleDelayPreferenceKey(null, uri),
            subtitleDelayPreferenceKey(null, uri),
        )
        assertNotEquals(
            subtitleDelayPreferenceKey(null, uri),
            subtitleDelayPreferenceKey(null, "content://external/provider/other-source"),
        )
        assertNull(subtitleDelayPreferenceKey(null, ""))
    }
}
