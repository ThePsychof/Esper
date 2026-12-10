package com.thepsychof.esper.ui.components

object MediaDeleteRequests {
    @Volatile
    var handler: (Long, String) -> Unit = { _, _ -> }
}