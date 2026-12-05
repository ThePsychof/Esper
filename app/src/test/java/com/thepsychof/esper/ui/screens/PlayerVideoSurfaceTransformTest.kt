package com.thepsychof.esper.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerVideoSurfaceTransformTest {
    @Test
    fun transformUsesOneScaleForBothAxesAndCentersTheDefaultFrame() {
        val transform = playerVideoSurfaceTransform(
            zoom = 1f,
            horizontalPosition = 0f,
            verticalPosition = 0f,
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 1_000f,
            surfaceHeightPx = 600f,
        )

        assertEquals(1f, transform.scale, 0f)
        assertEquals(0f, transform.translationXPx, 0f)
        assertEquals(0f, transform.translationYPx, 0f)
    }

    @Test
    fun translationStaysBoundedAndFollowsSliderDirectionAtMaximumZoom() {
        val transform = playerVideoSurfaceTransform(
            zoom = 3f,
            horizontalPosition = 1f,
            verticalPosition = -1f,
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 1_000f,
            surfaceHeightPx = 600f,
        )

        assertEquals(3f, transform.scale, 0f)
        assertTrue(transform.translationXPx > 0f)
        assertTrue(transform.translationYPx < 0f)
        assertTrue(kotlin.math.abs(transform.translationXPx) <= 1_200f)
        assertTrue(kotlin.math.abs(transform.translationYPx) <= 720f)
    }

    @Test
    fun adjustmentInputsAreClampedAndUnavailableSurfaceHasNoOffset() {
        val transform = playerVideoSurfaceTransform(
            zoom = 4f,
            horizontalPosition = 2f,
            verticalPosition = -2f,
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 0f,
            surfaceHeightPx = 0f,
        )

        assertEquals(3f, transform.scale, 0f)
        assertEquals(0f, transform.translationXPx, 0f)
        assertEquals(0f, transform.translationYPx, 0f)
    }

    @Test
    fun visibleFrameBoundsExcludeLetterboxedViewportArea() {
        val bounds = playerVisibleVideoFrameBounds(
            viewportWidthPx = 1_000f,
            viewportHeightPx = 1_000f,
            surfaceWidthPx = 1_000f,
            surfaceHeightPx = 500f,
            transform = PlayerVideoSurfaceTransform(1f, 0f, 0f),
        )

        assertEquals(0f, bounds?.leftPx ?: -1f, 0f)
        assertEquals(250f, bounds?.topPx ?: -1f, 0f)
        assertEquals(1_000f, bounds?.rightPx ?: -1f, 0f)
        assertEquals(750f, bounds?.bottomPx ?: -1f, 0f)
    }

    @Test
    fun visibleFrameBoundsFollowVideoZoomAndPositionWithinViewport() {
        val bounds = playerVisibleVideoFrameBounds(
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 800f,
            surfaceHeightPx = 450f,
            transform = PlayerVideoSurfaceTransform(1.5f, 100f, -50f),
        )

        assertEquals(0f, bounds?.leftPx ?: -1f, 0f)
        assertEquals(0f, bounds?.topPx ?: -1f, 0f)
        assertEquals(1_000f, bounds?.rightPx ?: -1f, 0f)
        assertEquals(587.5f, bounds?.bottomPx ?: -1f, 0.001f)
    }

    @Test
    fun subtitleFrameBoundsRetainTheFullTransformedFrameWhenItExceedsViewport() {
        val bounds = playerVideoFrameBounds(
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 800f,
            surfaceHeightPx = 450f,
            transform = PlayerVideoSurfaceTransform(1.5f, 100f, -50f),
        )

        assertEquals(0f, bounds?.leftPx ?: -1f, 0f)
        assertEquals(-87.5f, bounds?.topPx ?: -1f, 0.001f)
        assertEquals(1_200f, bounds?.rightPx ?: -1f, 0.001f)
        assertEquals(587.5f, bounds?.bottomPx ?: -1f, 0.001f)
    }

    @Test
    fun visibleFrameBoundsAreAbsentWhenVideoIsOutsideViewport() {
        val bounds = playerVisibleVideoFrameBounds(
            viewportWidthPx = 1_000f,
            viewportHeightPx = 600f,
            surfaceWidthPx = 100f,
            surfaceHeightPx = 100f,
            transform = PlayerVideoSurfaceTransform(1f, 600f, 0f),
        )

        assertEquals(null, bounds)
    }
}
