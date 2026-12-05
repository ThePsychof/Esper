package com.thepsychof.esper.ui

import androidx.navigation.navOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainNavigationOptionsTest {
    @Test
    fun mainDestinationNavigationOpensTheRootWithoutRestoringSavedSubscreens() {
        val startDestinationId = 42

        val options = navOptions {
            openMainNavigationRoot(startDestinationId)
        }

        assertEquals(startDestinationId, options.popUpToId)
        assertTrue(options.shouldLaunchSingleTop())
        assertFalse(options.shouldRestoreState())
    }

    @Test
    fun playerRouteTargetsPlaybackWithTheSelectedMedia() {
        val route = playerRoute(
            uri = "content://media/12",
            title = "Episode 1",
            mediaFileId = 12,
            encode = { it },
        )

        assertEquals("player?uri=content://media/12&title=Episode 1&mediaFileId=12", route)
    }
}
