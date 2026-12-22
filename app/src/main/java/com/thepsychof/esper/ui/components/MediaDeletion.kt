package com.thepsychof.esper.ui.components

object MediaDeleteRequests {
    @Volatile
    var handler: (Long, String) -> Unit = { _, _ -> }

    @Volatile
    var showHandler: (List<Long>, String) -> Unit = { _, _ -> }
}