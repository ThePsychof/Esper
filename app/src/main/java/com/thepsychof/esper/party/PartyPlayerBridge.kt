package com.thepsychof.esper.party

import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Connects the player to the party. The host sends its play/pause/seek state; guests follow it.
 * All player access stays on the main thread because the scope passed in is the ViewModel's.
 */
class PartyPlayerBridge(private val player: Player, private val scope: CoroutineScope) {
    private var debounce: Job? = null
    private val jobs = mutableListOf<Job>()

    init {
        jobs += scope.launch {
            PartySession.remoteState.collect { state -> if (state != null) apply(state) }
        }
        jobs += scope.launch {
            PartySession.guestJoined.collect { sendState(force = true) }
        }
        jobs += scope.launch {
            while (true) {
                delay(4_000)
                if (PartySession.isHost()) sendState(force = false)
            }
        }
    }

    fun isGuest(): Boolean = PartySession.isGuest()

    /** Host: a play, pause or seek happened. Wait briefly so a drag sends only its final position. */
    fun onLocalChange() {
        if (!PartySession.isHost()) return
        debounce?.cancel()
        debounce = scope.launch {
            delay(250)
            sendState(force = true)
        }
    }

    /** Guest: the player just became ready, so catch up to the host's latest state. */
    fun reapply() {
        if (!isGuest()) return
        PartySession.remoteState.value?.let(::apply)
    }

    fun stop() {
        debounce?.cancel()
        jobs.forEach { it.cancel() }
    }

    private fun sendState(force: Boolean) {
        if (player.playbackState == Player.STATE_IDLE) return
        PartySession.broadcastState(player.currentPosition.coerceAtLeast(0), player.playWhenReady, force)
    }

    private fun apply(state: PartySession.RemoteState) {
        if (!isGuest() || player.playbackState == Player.STATE_IDLE) return
        val elapsed = SystemClock.elapsedRealtime() - state.receivedAt
        val target = if (state.playing) state.at + PartySession.latencyMs + elapsed else state.at
        val limit = if (state.force) 300 else 1_500
        if (abs(player.currentPosition - target) > limit && player.isCurrentMediaItemSeekable) {
            player.seekTo(target.coerceAtLeast(0))
        }
        if (player.playWhenReady != state.playing) player.playWhenReady = state.playing
    }
}