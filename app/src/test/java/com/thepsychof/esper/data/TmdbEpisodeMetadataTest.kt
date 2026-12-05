package com.thepsychof.esper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TmdbEpisodeMetadataTest {
    @Test
    fun parsesEpisodeNamesAndStillPathsIndependently() {
        val metadata = parseTmdbEpisodeMetadata(
            """{"episodes":[
                {"episode_number":3,"name":"The Arrival","still_path":"/arrival.jpg"},
                {"episode_number":4,"name":"A New Day","still_path":null},
                {"episode_number":0,"name":"Invalid","still_path":"/invalid.jpg"}
            ]}""",
        )

        assertEquals(TmdbEpisodeMetadata("The Arrival", "/arrival.jpg"), metadata[3])
        assertEquals(TmdbEpisodeMetadata("A New Day", null), metadata[4])
        assertEquals(false, metadata.containsKey(0))
    }
}
