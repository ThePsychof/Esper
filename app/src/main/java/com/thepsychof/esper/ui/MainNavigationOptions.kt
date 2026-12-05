package com.thepsychof.esper.ui

import androidx.navigation.NavOptionsBuilder

internal fun NavOptionsBuilder.openMainNavigationRoot(startDestinationId: Int) {
    popUpTo(startDestinationId) {
        saveState = false
    }
    launchSingleTop = true
    restoreState = false
}
