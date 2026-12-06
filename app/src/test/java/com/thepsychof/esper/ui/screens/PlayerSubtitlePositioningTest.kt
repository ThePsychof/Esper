package com.thepsychof.esper.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSubtitlePositioningTest {
    @Test
    fun keepsSubtitleAboveVisibleControlBarWithClearance() {
        assertEquals(
            228f,
            playerSubtitleControlClearancePx(
                frameBottomPx = 1_000f,
                viewportHeightPx = 1_000f,
                controlBarHeightPx = 220f,
                gapPx = 8f,
            ),
            0f,
        )
    }

    @Test
    fun doesNotRaiseSubtitleWhenLetterboxedFrameIsAlreadyAboveControls() {
        assertEquals(
            0f,
            playerSubtitleControlClearancePx(
                frameBottomPx = 750f,
                viewportHeightPx = 1_000f,
                controlBarHeightPx = 220f,
                gapPx = 8f,
            ),
            0f,
        )
    }

    @Test
    fun keepsSubtitleWithinViewportWhenVideoFrameExtendsPastIt() {
        assertEquals(
            328f,
            playerSubtitleControlClearancePx(
                frameBottomPx = 1_100f,
                viewportHeightPx = 1_000f,
                controlBarHeightPx = 220f,
                gapPx = 8f,
            ),
            0f,
        )
    }
}
