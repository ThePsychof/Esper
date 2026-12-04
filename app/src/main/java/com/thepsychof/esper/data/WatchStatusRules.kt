package com.thepsychof.esper.data

enum class WatchState {
    NONE,
    ACTIVE,
    FINISHED,
}

object WatchStatusRules {
    fun create(
        state: WatchState,
        mediaFileId: Long,
        positionMs: Long,
        durationMs: Long,
        updatedAt: Long,
        existingId: Long = 0,
    ): PlaybackStatus? = when (state) {
        WatchState.NONE -> null
        WatchState.ACTIVE -> PlaybackStatus(
            id = existingId,
            mediaFileId = mediaFileId,
            positionMs = positionMs.coerceAtLeast(0),
            durationMs = durationMs.coerceAtLeast(0),
            isWatched = false,
            updatedAt = updatedAt,
        )
        WatchState.FINISHED -> PlaybackStatus(
            id = existingId,
            mediaFileId = mediaFileId,
            positionMs = durationMs.coerceAtLeast(0),
            durationMs = durationMs.coerceAtLeast(0),
            isWatched = true,
            updatedAt = updatedAt,
        )
    }

    fun state(status: PlaybackStatus?): WatchState = when {
        status == null -> WatchState.NONE
        status.isWatched -> WatchState.FINISHED
        else -> WatchState.ACTIVE
    }
}
