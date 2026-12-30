package com.thepsychof.esper.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import com.thepsychof.esper.data.EsperDataSourceFactory
import com.thepsychof.esper.data.isNasUri
import com.thepsychof.esper.data.fetchNasSubtitles
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlaybackException
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderManager
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegMediaSourceFactory
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.PlaybackQueueItem
import com.thepsychof.esper.data.PlayerSettings
import com.thepsychof.esper.data.PlayerSettingsRepository
import com.thepsychof.esper.data.PlaybackRepository
import com.thepsychof.esper.data.PlaybackStatus
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.EpisodePlaybackInfo
import com.thepsychof.esper.data.CombinedEpisodeRules
import com.thepsychof.esper.data.WatchState
import com.thepsychof.esper.party.PartyPlayerBridge
import com.thepsychof.esper.party.PartySession
import com.thepsychof.esper.data.FilenameParser
import com.thepsychof.esper.data.MediaKind
import com.thepsychof.esper.data.MetadataRepository
import com.thepsychof.esper.data.NetworkWatchSelection
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.data.matchTmdbCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

data class PlayerUiState(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val isPlaying: Boolean = false,
    val isReady: Boolean = false,
    val error: String? = null,
    val status: PlaybackStatus? = null,
    val previousEpisode: MediaFile? = null,
    val nextEpisode: MediaFile? = null,
    val playbackQueue: List<PlaybackQueueItem> = emptyList(),
    val mediaFile: MediaFile? = null,
    val mediaTitle: String? = null,
    val episodeInfo: EpisodePlaybackInfo? = null,
    val playbackSpeed: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoPixelRatio: Float = 1f,
    val subtitleText: String? = null,
    val isEnded: Boolean = false,
    val trackRevision: Int = 0,
    val externalSubtitleDelaySupported: Boolean = false,
    val subtitleDelayMs: Int = 0,
    val isExternalSubtitleActive: Boolean = false,
    val externalSubtitleError: String? = null,
    val resumedFromMs: Long? = null,
    val unsupportedVideoFormat: String? = null,
    val networkWatchPrompt: Boolean = false,
    val sleepRemainingMs: Long? = null,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
)

data class NetworkWatchHint(
    val title: String,
    val isMovie: Boolean,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val candidate: TmdbCandidate? = null,
)

data class TrackOption(
    val label: String,
    val details: String?,
    val group: TrackGroup,
    val trackIndex: Int,
    val trackType: Int,
    val supportsDelay: Boolean = false,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = PlaybackRepository(DatabaseProvider.get(application))
    private val memory = application.getSharedPreferences("player_memory", 0)
    private val _cues = MutableStateFlow<List<androidx.media3.common.text.Cue>>(emptyList())
    val cues = _cues.asStateFlow()
    private val _voiceBoost = MutableStateFlow(memory.getBoolean("voice_boost", false))
    val voiceBoost: StateFlow<Boolean> = _voiceBoost.asStateFlow()
    private var voiceEqualizer: android.media.audiofx.Equalizer? = null
    private val _volumeBoostEnabled = MutableStateFlow(false)
    val volumeBoostEnabled: StateFlow<Boolean> = _volumeBoostEnabled.asStateFlow()
    private val _volumeBoostPercent = MutableStateFlow(100)
    val volumeBoostPercent: StateFlow<Int> = _volumeBoostPercent.asStateFlow()
    private var loudnessEnhancer: android.media.audiofx.LoudnessEnhancer? = null
    private val playerSettingsRepository = PlayerSettingsRepository(application)
    private val _playerSettings = MutableStateFlow(playerSettingsRepository.read())
    private val dataSourceFactory = EsperDataSourceFactory(application.applicationContext)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private val mediaSourceFactory = FfmpegMediaSourceFactory(dataSourceFactory)
    val playerSettings: StateFlow<PlayerSettings> = _playerSettings.asStateFlow()
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private val decoderManager = DecoderManager()
    private var videoFallbackUsed = false
    private var audioFallbackUsed = false

    val player: ExoPlayer = ExoPlayer.Builder(
        application.applicationContext,
        NextRenderersFactory(application.applicationContext)
            .setDecoderManager(decoderManager),
    )
        .setLoadControl(buildLoadControl())
        .build()
        .also { decoderManager.attach(it) }
    private val partyBridge = PartyPlayerBridge(player, viewModelScope)
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()
    private var mediaFileId: Long? = null
    private var persistenceJob: Job? = null
    private var initializedUri: String? = null
    private var currentUri: String? = null
    private var completionRecordedForCurrentMedia = false
    private var playbackSessionId: String = java.util.UUID.randomUUID().toString()
    private val recordedEpisodeNumbers = mutableSetOf<Int>()
    private data class ExternalSubtitle(
        val sourceUri: Uri,
        val mimeType: String,
        val label: String,
        val sourceFile: File,
        val cues: List<TimedSubtitleCue>,
        val supportsDelay: Boolean,
    )

    private val externalSubtitles = mutableListOf<ExternalSubtitle>()
    private val subtitleCacheFiles = mutableListOf<File>()
    private val _externalSubtitleText = MutableStateFlow<String?>(null)
    val externalSubtitleText: StateFlow<String?> = _externalSubtitleText.asStateFlow()
    private var selectedExternalSubtitle: ExternalSubtitle? = null
    private var externalSubtitleUpdateJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = refresh()
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            partyBridge.onLocalChange()
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) partyBridge.onLocalChange()
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            refresh()
            if (playbackState == Player.STATE_READY) partyBridge.reapply()
            if (playbackState == Player.STATE_READY) {
                // A link that plays again is no longer gray.
                currentUri?.let { com.thepsychof.esper.data.StreamLinks.setDead(getApplication(), it, false) }
            }
            if (playbackState == Player.STATE_ENDED && !completionRecordedForCurrentMedia) {
                completionRecordedForCurrentMedia = true
                if (mediaFileId == null && (isNetworkStream(currentUri) || PartySession.isActive())) {
                    networkWatchEndedAtMs = System.currentTimeMillis()
                    _state.value = _state.value.copy(networkWatchPrompt = true)
                }
                val sessionId = playbackSessionId
                val episodeNumbers = _state.value.episodeInfo?.let {
                    listOf(it.episodeNumber) + it.additionalEpisodeNumbers
                }.orEmpty()
                viewModelScope.launch {

                    mediaFileId?.let {
                        val duration = player.duration.takeIf { value -> value != C.TIME_UNSET }
                            ?.coerceAtLeast(0) ?: 0
                        repository.recordPlaybackCompletion(it, duration, sessionId, episodeNumbers)
                        _state.value = _state.value.copy(status = repository.status(it))
                    }
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            applyVoiceBoost()
            // The old enhancer belongs to the old session.
            loudnessEnhancer?.release()
            loudnessEnhancer = null
            applyVolumeBoost()
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTrackState()
        }

        override fun onCues(cueGroup: CueGroup) {
            if (selectedExternalSubtitle != null) return
            val shownCues = mergeStackedCues(cueGroup.cues)
            _cues.value = shownCues
            val text = shownCues.mapNotNull { it.text?.toString() }
                .filter(String::isNotBlank)
                .joinToString("\n")
                .takeIf(String::isNotBlank)
            _state.value = _state.value.copy(subtitleText = text)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.value = _state.value.copy(
                videoWidth = videoSize.width,
                videoHeight = videoSize.height,
            )
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
            _state.value = _state.value.copy(playbackSpeed = playbackParameters.speed)
        }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.w("EsperPlayer", "Playback error ${error.errorCodeName}", error)
            if (retryWithFfmpeg(error)) return
            if (retryAutomatically(error)) return
            val status = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()?.responseCode
            if (status in listOf(401, 403, 404, 410)) {
                // The server refused the link itself. A lost connection never gets here.
                currentUri?.takeIf { com.thepsychof.esper.data.isStreamLink(it) }
                    ?.let { com.thepsychof.esper.data.StreamLinks.setDead(getApplication(), it, true) }
            }
            _state.value = _state.value.copy(
                error = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "The stream could not be reached. Check the link and your connection."
                    else -> "This video could not be played by the available device decoders."
                },
                isReady = false,
            )
        }
    }

    init {
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.setPlaybackSpeed(_playerSettings.value.defaultSpeed)
        player.addListener(listener)
        applyVoiceBoost()
        // Suspended until an A-B loop is actually set, so no idle wakeups.
        viewModelScope.launch {
            _state.map { it.loopStartMs to it.loopEndMs }
                .distinctUntilChanged()
                .collectLatest { (start, end) ->
                    if (start == null || end == null) return@collectLatest
                    while (true) {
                        delay(150)
                        if (!partyBridge.isGuest() && player.currentPosition >= end) {
                            player.seekTo(start)
                        }
                    }
                }
        }
        persistenceJob = viewModelScope.launch {
            var lastPersistedAt = SystemClock.elapsedRealtime()
            var lastPersistedPosition = -1L
            while (true) {
                delay(1_000)
                refresh()
                val now = SystemClock.elapsedRealtime()
                if (now - lastPersistedAt >= 5_000) {
                    // Paused or stopped: the position hasn't moved, so skip the write.
                    val position = player.currentPosition
                    if (position != lastPersistedPosition) {
                        persistPosition()
                        lastPersistedPosition = position
                    }
                    lastPersistedAt = now
                }
            }
        }
    }

    fun open(uri: String, fileId: Long?) {
        if (initializedUri == uri) return
        initializedUri = uri
        resetDecoderFallbacks()
        currentUri = uri
        selectedExternalSubtitle = null
        externalSubtitleUpdateJob?.cancel()
        _externalSubtitleText.value = null
        externalSubtitles.clear()
        mediaFileId = fileId
        completionRecordedForCurrentMedia = false
        playbackSessionId = java.util.UUID.randomUUID().toString()
        recordedEpisodeNumbers.clear()
        _state.value = PlayerUiState(
            error = null,
            subtitleDelayMs = playerSettingsRepository.readSubtitleDelayForTitle(fileId, uri),
        )
        viewModelScope.launch {
            // Only what playback itself needs is loaded before prepare.
            val saved = fileId?.let { repository.status(it) }
            val episodeInfo = fileId?.let { repository.episodeInfo(it) }
            if (currentUri != uri) return@launch
            val resumeAt = saved?.takeIf { !it.isWatched && it.positionMs > 0 }?.positionMs
            _state.value = _state.value.copy(
                status = saved,
                episodeInfo = episodeInfo,
                resumedFromMs = resumeAt,
            )
            setMediaSource(uri, resumeAt)
            applySubtitlePreference()
            player.prepare()
            player.setPlaybackSpeed(_playerSettings.value.defaultSpeed)
            memory.getFloat("title:${titleKey()}:speed", 0f).takeIf { it > 0f }?.let { player.setPlaybackSpeed(it) }
            player.playWhenReady = true
            refresh()

            val previousEpisode = fileId?.let { repository.previousEpisode(it) }
            val nextEpisode = fileId?.let { repository.nextEpisode(it) }
            val playbackQueue = fileId?.let { repository.playbackQueue(it) }.orEmpty()
            val mediaFile = fileId?.let { repository.mediaFile(it) }
            val mediaTitle = fileId?.let { repository.mediaTitle(it) }
            if (currentUri != uri) return@launch
            _state.value = _state.value.copy(
                previousEpisode = previousEpisode,
                nextEpisode = nextEpisode,
                playbackQueue = playbackQueue,
                mediaFile = mediaFile,
                mediaTitle = mediaTitle,
            )
            restoreSubtitle(uri)
            loadNasSubtitles(uri)
        }
    }

    /** Adds all NAS sidecar subtitles at once, so playback reloads only one time. */
    private suspend fun loadNasSubtitles(uri: String) {
        val fetched = fetchNasSubtitles(getApplication<Application>(), uri)
        if (fetched.isEmpty()) return
        synchronized(subtitleCacheFiles) { subtitleCacheFiles += fetched.map { it.file } }
        val added = withContext(Dispatchers.IO) {
            fetched.mapNotNull { item ->
                runCatching {
                    if (item.mimeType != MimeTypes.APPLICATION_TTML) convertToUtf8(item.file)
                    val shiftable = item.mimeType == MimeTypes.APPLICATION_SUBRIP ||
                        item.mimeType == MimeTypes.TEXT_VTT
                    val cues = if (shiftable) {
                        SubtitleTiming.parse(item.file.readText(Charsets.UTF_8))
                    } else {
                        emptyList()
                    }
                    ExternalSubtitle(
                        sourceUri = Uri.fromFile(item.file),
                        mimeType = item.mimeType,
                        label = item.label,
                        sourceFile = item.file,
                        cues = cues,
                        supportsDelay = shiftable && cues.isNotEmpty(),
                    )
                }.getOrNull()
            }
        }
        // Another video may have been opened while these were downloading.
        if (currentUri != uri || added.isEmpty()) return
        externalSubtitles += added
        replaceCurrentMediaItem(uri)
        val textEnabled = C.TRACK_TYPE_TEXT !in player.trackSelectionParameters.disabledTrackTypes
        if (textEnabled && _state.value.subtitleDelayMs != 0) {
            added.firstOrNull { it.supportsDelay }?.let(::activateExternalSubtitle)
        }
    }

    private val metadataRepository = MetadataRepository(DatabaseProvider.get(application))
    private var networkWatchEndedAtMs: Long = 0L

    private fun isNetworkStream(uri: String?): Boolean =
        uri != null && (uri.startsWith("http://", ignoreCase = true) ||
            uri.startsWith("https://", ignoreCase = true) ||
            isNasUri(uri))

    private fun networkNameCandidates(uri: String): List<String> {
        val parsed = Uri.parse(uri)
        val knownExtensions = setOf(
            "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v",
            "ts", "m2ts", "mpg", "mpeg", "m3u8", "mpd", "ogv", "3gp",
        )
        val generic = setOf(
            "master", "index", "playlist", "manifest", "video", "stream", "chunklist",
            "main", "hls", "dash", "media", "file", "download", "watch", "play",
            "movie", "movies", "series", "tv", "shows", "videos", "content", "vod",
        )
        val names = mutableListOf<String>()
        listOf("filename", "file", "name", "title").forEach { key ->
            parsed.getQueryParameter(key)?.takeIf(String::isNotBlank)?.let(names::add)
        }
        parsed.pathSegments.asReversed().take(4).forEach { names += it }
        return names.mapNotNull { raw ->
            val name = raw.trim()
            val extension = name.substringAfterLast('.', "").lowercase()
            val known = extension in knownExtensions
            val base = if (known) name.substringBeforeLast('.') else name
            when {
                base.length < 3 || base.lowercase() in generic -> null
                known -> name
                else -> "$name.mp4"
            }
        }
    }

    private fun localDisplayName(uri: Uri): String? =
        runCatching {
            getApplication<Application>().contentResolver
                .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.takeIf(String::isNotBlank)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)

    suspend fun guessNetworkWatch(): NetworkWatchHint? {
        val uri = currentUri ?: return null
        val names = if (isNetworkStream(uri)) {
            networkNameCandidates(uri)
        } else {
            withContext(Dispatchers.IO) { listOfNotNull(localDisplayName(Uri.parse(uri))) }
        }
        val parsed = names
            .map { FilenameParser.parse(it) }
            .firstOrNull { it.kind != MediaKind.UNKNOWN && !it.title.isNullOrBlank() }
            ?: return null
        val title = parsed.title.orEmpty()
        val isMovie = parsed.kind == MediaKind.MOVIE
        val hint = NetworkWatchHint(
            title = title,
            isMovie = isMovie,
            seasonNumber = parsed.season.takeUnless { isMovie },
            episodeNumber = parsed.episode.takeUnless { isMovie },
        )
        lastNetworkGuess = hint
        return try {
            val candidates = metadataRepository.search(title, parsed.year, parsed.kind)
            hint.copy(candidate = matchTmdbCandidate(title, parsed.year, candidates).candidate)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            hint
        }
    }

    suspend fun searchNetworkTitle(query: String, movie: Boolean): List<TmdbCandidate> =
        metadataRepository.search(query, null, if (movie) MediaKind.MOVIE else MediaKind.TV_EPISODE)

    suspend fun recordNetworkWatch(selection: NetworkWatchSelection): Boolean =
        try {
            repository.recordNetworkWatch(selection, networkWatchEndedAtMs)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            false
        }

    private var lastNetworkGuess: NetworkWatchHint? = null

    /** "Later": keep this watch on the Unidentified page instead of losing it. */
    suspend fun savePendingWatch(
        title: String,
        isMovie: Boolean,
        seasonNumber: Int?,
        episodeNumber: Int?,
        userSelected: Boolean,
    ): Boolean =
        try {
            // Season and episode are only kept when they came from the file name or the user.
            val trusted = userSelected || lastNetworkGuess?.episodeNumber != null
            repository.recordPendingWatch(
                title = title,
                isMovie = isMovie,
                year = null,
                seasonNumber = seasonNumber.takeIf { !isMovie && trusted },
                episodeNumber = episodeNumber.takeIf { !isMovie && trusted },
                watchedAtMs = networkWatchEndedAtMs,
                source = if (PartySession.isActive()) "party" else "network",
            )
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            false
        }

    fun dismissNetworkWatchPrompt() {
        _state.value = _state.value.copy(networkWatchPrompt = false)
    }

    fun dismissResume() {
        _state.value = _state.value.copy(resumedFromMs = null)
    }

    fun startOver() {
        player.seekTo(0)
        dismissResume()
    }

    private suspend fun restoreSubtitle(uri: String) {
        val saved = memory.getString("subtitle:$uri", null)?.split('\n') ?: return
        if (saved.size != 3) return
        val readable = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openInputStream(Uri.parse(saved[0]))
                    ?.use { true } ?: false
            }.getOrDefault(false)
        }
        if (readable) {
            addExternalSubtitle(saved[0], saved[1], saved[2])
        } else {
            memory.edit().remove("subtitle:$uri").apply()
        }
    }

    private fun convertToUtf8(file: File) {
        val bytes = file.readBytes()
        if (bytes.size < 2) return
        val first = bytes[0].toInt() and 0xFF
        val second = bytes[1].toInt() and 0xFF
        if ((first == 0xFF && second == 0xFE) || (first == 0xFE && second == 0xFF)) {
            file.writeText(String(bytes, Charsets.UTF_16))
            return
        }
        if (runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)) }.isSuccess) {
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
            ) {
                file.writeBytes(bytes.copyOfRange(3, bytes.size))
            }
            return
        }
        // Many high bytes means Persian/Arabic, few means Western European
        val high = bytes.count { (it.toInt() and 0xFF) >= 0xC0 }
        val charset = if (high > bytes.size * 0.15) "windows-1256" else "windows-1252"
        file.writeText(String(bytes, java.nio.charset.Charset.forName(charset)))
    }

    fun togglePlayback() {
        if (partyBridge.isGuest()) return
        if (player.playbackState == Player.STATE_ENDED) {
            completionRecordedForCurrentMedia = false
            playbackSessionId = java.util.UUID.randomUUID().toString()
            recordedEpisodeNumbers.clear()
            player.seekTo(0)
        }
        if (player.isPlaying) player.pause() else player.play()
        refresh()
    }

    fun retry() {
        val uri = currentUri ?: return
        val position = player.currentPosition.coerceAtLeast(0).takeIf { it > 0 }
            ?: _state.value.positionMs.coerceAtLeast(0)
        val shouldResume = player.playWhenReady
        _state.value = _state.value.copy(error = null, isReady = false)
        setMediaSource(uri, position)
        player.prepare()
        player.playWhenReady = shouldResume || position == 0L
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

    fun seekTo(positionMs: Long) {
        if (partyBridge.isGuest()) return
        val duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0)
        val target = positionMs.coerceAtLeast(0).let { requested ->
            duration?.let(requested::coerceAtMost) ?: requested
        }
        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
        player.seekTo(target)
        refresh()
    }

    private var lastPreviewAt = 0L

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun previewSeek(positionMs: Long) {
        if (partyBridge.isGuest()) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPreviewAt < 100) return
        // Wait until the previous seek has finished
        if (player.playbackState != Player.STATE_READY) return
        lastPreviewAt = now
        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
        player.seekTo(positionMs.coerceAtMost((player.duration - 1_000).coerceAtLeast(0)))
    }

    fun setPlaybackSpeed(speed: Float) {
        if (partyBridge.isGuest()) return
        player.setPlaybackSpeed(speed.coerceIn(0.25f, 4f))
    }

    fun chooseSpeed(speed: Float) {
        if (partyBridge.isGuest()) return
        val clamped = speed.coerceIn(0.25f, 4f)
        setPlaybackSpeed(clamped)
        memory.edit().putFloat("title:${titleKey()}:speed", clamped).apply()
    }

    private var sleepJob: Job? = null

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) {
            _state.value = _state.value.copy(sleepRemainingMs = null)
            return
        }
        val endsAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepJob = viewModelScope.launch {
            while (true) {
                val left = endsAt - SystemClock.elapsedRealtime()
                if (left <= 0) break
                _state.value = _state.value.copy(sleepRemainingMs = left)
                delay(1_000)
            }
            player.pause()
            _state.value = _state.value.copy(sleepRemainingMs = null)
        }
    }

    fun setVoiceBoost(enabled: Boolean) {
        _voiceBoost.value = enabled
        memory.edit().putBoolean("voice_boost", enabled).apply()
        applyVoiceBoost()
    }

    fun setVolumeBoostEnabled(enabled: Boolean) {
        _volumeBoostEnabled.value = enabled
        if (!enabled) setVolumeBoostPercent(100)
    }

    fun setVolumeBoostPercent(percent: Int) {
        val level = if (_volumeBoostEnabled.value) percent.coerceIn(100, 200) else 100
        if (level == _volumeBoostPercent.value) return
        _volumeBoostPercent.value = level
        applyVolumeBoost()
    }

    private fun applyVolumeBoost() {
        val session = player.audioSessionId
        val level = _volumeBoostPercent.value
        if (level <= 100 || session == C.AUDIO_SESSION_ID_UNSET) {
            loudnessEnhancer?.release()
            loudnessEnhancer = null
            return
        }
        val enhancer = loudnessEnhancer
            ?: runCatching { android.media.audiofx.LoudnessEnhancer(session) }.getOrNull()
            ?: return
        loudnessEnhancer = enhancer
        runCatching {
            // Millibels: 200% adds 10 dB.
            enhancer.setTargetGain((level - 100) * 10)
            enhancer.enabled = true
        }
    }

    private fun applyVoiceBoost() {
        voiceEqualizer?.release()
        voiceEqualizer = null
        val session = player.audioSessionId
        if (!_voiceBoost.value || session == C.AUDIO_SESSION_ID_UNSET) return
        voiceEqualizer = runCatching {
            android.media.audiofx.Equalizer(0, session).apply {
                val range = bandLevelRange
                for (index in 0 until numberOfBands.toInt()) {
                    val band = index.toShort()
                    // Frequencies are in milliHertz, levels in millibels.
                    val level = when (getCenterFreq(band)) {
                        in 0..300_000 -> -400
                        in 500_000..4_000_000 -> 500
                        else -> 0
                    }
                    setBandLevel(band, level.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
                enabled = true
            }
        }.getOrNull()
    }

    fun cycleLoop() {
        val current = _state.value
        val position = player.currentPosition.coerceAtLeast(0)
        val start = current.loopStartMs
        _state.value = when {
            start == null -> current.copy(loopStartMs = position, loopEndMs = null)
            current.loopEndMs == null ->
                if (position > start + 500) current.copy(loopEndMs = position) else current
            else -> current.copy(loopStartMs = null, loopEndMs = null)
        }
    }

    fun addExternalSubtitle(uri: String, mimeType: String, label: String) {
        val subtitleUri = Uri.parse(uri)
        if (externalSubtitles.any { it.sourceUri == subtitleUri }) return
        _state.value = _state.value.copy(externalSubtitleError = null)
        viewModelScope.launch {
            try {
                val subtitle = withContext(Dispatchers.IO) {
                    val extension = when (mimeType) {
                        MimeTypes.APPLICATION_SUBRIP -> "srt"
                        MimeTypes.TEXT_VTT -> "vtt"
                        MimeTypes.TEXT_SSA -> "ass"
                        MimeTypes.APPLICATION_TTML -> "ttml"
                        else -> "txt"
                    }
                    val sourceFile = File(getApplication<Application>().cacheDir, "subtitle-${UUID.randomUUID()}.$extension")
                    try {
                        val input = getApplication<Application>().contentResolver.openInputStream(subtitleUri)
                            ?: throw IOException("The selected subtitle file could not be opened.")
                        input.use { stream ->
                            sourceFile.outputStream().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                var totalBytes = 0L
                                while (true) {
                                    val read = stream.read(buffer)
                                    if (read < 0) break
                                    totalBytes += read
                                    if (totalBytes > MAX_SUBTITLE_FILE_BYTES) {
                                        throw IOException("Subtitle files larger than 10 MB are not supported.")
                                    }
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                        if (mimeType != MimeTypes.APPLICATION_TTML) convertToUtf8(sourceFile)
                        val shiftable = mimeType == MimeTypes.APPLICATION_SUBRIP || mimeType == MimeTypes.TEXT_VTT
                        val cues = if (shiftable) {
                            SubtitleTiming.parse(sourceFile.readText(Charsets.UTF_8))
                        } else {
                            emptyList()
                        }
                        ExternalSubtitle(
                            sourceUri = subtitleUri,
                            mimeType = mimeType,
                            label = label,
                            sourceFile = sourceFile,
                            cues = cues,
                            supportsDelay = shiftable && cues.isNotEmpty(),
                        )
                    } catch (error: IOException) {
                        sourceFile.delete()
                        throw error
                    } catch (error: SecurityException) {
                        sourceFile.delete()
                        throw error
                    }
                }
                externalSubtitles += subtitle
                runCatching {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        subtitleUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                memory.edit().putString("subtitle:$currentUri", "$uri\n$mimeType\n$label").apply()
                synchronized(subtitleCacheFiles) { subtitleCacheFiles += subtitle.sourceFile }
                _state.value = _state.value.copy(externalSubtitleError = null)
                currentUri?.let(::replaceCurrentMediaItem)
                if (subtitle.supportsDelay && _state.value.subtitleDelayMs != 0) {
                    activateExternalSubtitle(subtitle)
                }
            } catch (error: IOException) {
                _state.value = _state.value.copy(
                    externalSubtitleError = error.message ?: "The subtitle file could not be read.",
                )
            } catch (error: SecurityException) {
                _state.value = _state.value.copy(
                    externalSubtitleError = error.message ?: "Esper cannot access the selected subtitle file.",
                )
            }
        }
    }

    fun setSubtitleDelay(delayMs: Int) {
        updateSubtitleDelay(delayMs)
        persistSubtitleDelay()
    }

    fun updateSubtitleDelay(delayMs: Int) {
        val subtitle = selectedExternalSubtitle
            ?: tracks(C.TRACK_TYPE_TEXT).firstOrNull(::isTrackSelected)
                ?.takeIf { it.supportsDelay }
                ?.let { selected -> externalSubtitles.firstOrNull { it.label == selected.label } }
            ?: return
        val newDelay = delayMs.coerceIn(-10_000, 10_000)
        if (newDelay == _state.value.subtitleDelayMs) return
        _state.value = _state.value.copy(subtitleDelayMs = newDelay)
        if (selectedExternalSubtitle === subtitle) updateExternalSubtitleText()
        else activateExternalSubtitle(subtitle)
    }

    fun persistSubtitleDelay() {
        currentUri?.let { uri ->
            playerSettingsRepository.saveSubtitleDelayForTitle(
                mediaFileId,
                uri,
                _state.value.subtitleDelayMs,
            )
        }
    }

    fun updatePlayerSettings(update: (PlayerSettings) -> PlayerSettings) {
        val current = _playerSettings.value
        val updated = update(current)
        playerSettingsRepository.save(updated)
        _playerSettings.value = updated
        if (updated.defaultSpeed != current.defaultSpeed) setPlaybackSpeed(updated.defaultSpeed)
        if (updated.subtitlesEnabledByDefault != current.subtitlesEnabledByDefault) {
            memory.edit().remove("text_enabled").apply()
            if (!updated.subtitlesEnabledByDefault) deactivateExternalSubtitle()
            applySubtitlePreference()
        }
    }

    fun selectTrack(option: TrackOption) {
        val language = option.group.getFormat(option.trackIndex).language?.takeIf { it != "und" }
        if (option.trackType == C.TRACK_TYPE_TEXT) {
            memory.edit().putBoolean("text_enabled", true)
                .putBoolean("title:${titleKey()}:text_enabled", true).apply()
            language?.let {
                memory.edit().putString("text_language", it)
                    .putString("title:${titleKey()}:text_language", it).apply()
            }
        } else if (option.trackType == C.TRACK_TYPE_AUDIO) {
            language?.let {
                memory.edit().putString("audio_language", it)
                    .putString("title:${titleKey()}:audio_language", it).apply()
            }
        }
        if (option.trackType == C.TRACK_TYPE_TEXT) {
            val external = externalSubtitles.firstOrNull {
                it.supportsDelay && it.label == option.label
            }
            if (external != null) {
                activateExternalSubtitle(external)
                return
            }
            deactivateExternalSubtitle()
        }
        val parameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(option.trackType)
            .setTrackTypeDisabled(option.trackType, false)
            .setOverrideForType(
                androidx.media3.common.TrackSelectionOverride(option.group, listOf(option.trackIndex)),
            )
        player.trackSelectionParameters = parameters.build()
    }

    fun disableTrackType(trackType: Int) {
        if (trackType == C.TRACK_TYPE_TEXT) memory.edit().putBoolean("text_enabled", false)
            .putBoolean("title:${titleKey()}:text_enabled", false).apply()
        if (trackType == C.TRACK_TYPE_TEXT) deactivateExternalSubtitle()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(trackType)
            .setTrackTypeDisabled(trackType, trackType == C.TRACK_TYPE_TEXT)
            .build()
    }

    fun isTrackSelected(option: TrackOption): Boolean =
        (option.trackType == C.TRACK_TYPE_TEXT &&
            selectedExternalSubtitle?.let { it.supportsDelay && it.label == option.label } == true) ||
            player.currentTracks.groups.any { group ->
            group.mediaTrackGroup == option.group && group.isTrackSelected(option.trackIndex)
        }

    fun playbackInformation(): List<String> {
        val groups = player.currentTracks.groups
        val video = groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
            ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }
        val audio = groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
            ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) }
        return buildList {
            if (video != null && video.width > 0 && video.height > 0) {
                add("Video: ${video.width} × ${video.height}")
                val ratio = video.width.toFloat() * video.pixelWidthHeightRatio / video.height
                if (ratio.isFinite() && ratio > 0f) add("Aspect ratio: ${"%.2f".format(ratio)}:1")
            }
            video?.frameRate?.takeIf { it > 0f }?.let { add("Frame rate: ${"%.2f".format(it)} fps") }
            video?.let { format ->
                (format.codecs ?: format.sampleMimeType)?.takeIf(String::isNotBlank)?.let {
                    add("Video codec: $it")
                }
            }
            audio?.language?.takeIf { it.isNotBlank() && it != "und" }?.let { add("Audio language: $it") }
            audio?.let { format ->
                (format.codecs ?: format.sampleMimeType)?.takeIf(String::isNotBlank)?.let {
                    add("Audio codec: $it")
                }
                format.channelCount.takeIf { it > 0 }?.let { add("Audio channels: $it") }
            }
            _state.value.mediaFile?.let { file ->
                add("File: ${file.displayName}")
                if (file.sizeBytes > 0) add("File size: ${formatFileSize(file.sizeBytes)}")
            }
            add("Playback position: ${formatDuration(player.currentPosition)}")
            add("Playback speed: ${player.playbackParameters.speed}×")
            add("Duration: ${formatDuration(player.duration)}")
        }
    }

    fun tracks(trackType: Int): List<TrackOption> =
        player.currentTracks.groups.flatMap { group ->
            if (group.type != trackType) return@flatMap emptyList()
            (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
                val format = group.getTrackFormat(index)
                val display = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() }
                    ?: "Track ${index + 1}"
                val details = buildList {
                    format.language?.takeIf { it.isNotBlank() && it != "und" && it != display }?.let(::add)
                    (format.codecs ?: format.sampleMimeType)?.takeIf(String::isNotBlank)?.let(::add)
                    format.channelCount.takeIf { trackType == C.TRACK_TYPE_AUDIO && it > 0 }
                        ?.let { add("$it channels") }
                }.joinToString(" · ").takeIf(String::isNotBlank)
                val external = if (trackType == C.TRACK_TYPE_TEXT) {
                    externalSubtitles.firstOrNull { it.label == display }
                } else {
                    null
                }
                TrackOption(
                    label = display,
                    details = details,
                    group = group.mediaTrackGroup,
                    trackIndex = index,
                    trackType = trackType,
                    supportsDelay = external?.supportsDelay == true,
                )
            }
        }

    fun setManualStatus(state: WatchState) = viewModelScope.launch {
        val id = mediaFileId ?: return@launch
        val duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
        repository.setState(id, state, player.currentPosition, duration)
        _state.value = _state.value.copy(status = repository.status(id))
    }

    fun persistPosition(onPersisted: (() -> Unit)? = null) {
        val id = mediaFileId
        if (id == null) {
            onPersisted?.invoke()
            return
        }
        val position = player.currentPosition.coerceAtLeast(0)
        val duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
        viewModelScope.launch {
            repository.saveProgress(id, position, duration)
            _state.value = _state.value.copy(status = repository.status(id))
            onPersisted?.invoke()
        }
    }

    private fun refresh() {
        val duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0) ?: 0
        val position = player.currentPosition.coerceAtLeast(0)
        _state.value = _state.value.copy(
            positionMs = position,
            durationMs = duration,
            isPlaying = player.isPlaying,
            isReady = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED,
            playbackSpeed = player.playbackParameters.speed,
            videoWidth = player.videoSize.width,
            videoHeight = player.videoSize.height,
            videoPixelRatio = player.videoSize.pixelWidthHeightRatio,
            isEnded = player.playbackState == Player.STATE_ENDED,
        )
        val info = _state.value.episodeInfo ?: return
        val episodeNumbers = listOf(info.episodeNumber) + info.additionalEpisodeNumbers
        if (episodeNumbers.size > 1 && duration > 0) {
            CombinedEpisodeRules.episodeNumbersReached(position, duration, episodeNumbers)
                .filter(recordedEpisodeNumbers::add)
                .forEach { episodeNumber ->
                    val id = mediaFileId ?: return@forEach
                    val sessionId = playbackSessionId
                    viewModelScope.launch {
                        repository.recordPlaybackEpisode(id, episodeNumber, sessionId)
                    }
                }
        }
    }

    /**
     * Cues without an explicit position are all drawn at the same bottom spot, so two of them
     * active at the same timestamp (overlapping entries, duplicated lines) print on top of each
     * other. Merge them into one stacked cue and drop exact duplicates. Positioned cues
     * (typeset signs) and bitmap cues stay untouched.
     */
    private fun mergeStackedCues(
        cues: List<androidx.media3.common.text.Cue>,
    ): List<androidx.media3.common.text.Cue> {
        if (cues.size < 2) return cues
        val stacked = cues.filter {
            it.bitmap == null && !it.text.isNullOrBlank() &&
                it.line == androidx.media3.common.text.Cue.DIMEN_UNSET &&
                it.position == androidx.media3.common.text.Cue.DIMEN_UNSET
        }
        if (stacked.size < 2) return cues
        val merged = android.text.SpannableStringBuilder()
        val seen = HashSet<String>()
        for (cue in stacked) {
            val text = cue.text ?: continue
            if (!seen.add(text.toString().trim())) continue
            if (merged.length > 0) merged.append('\n')
            merged.append(text)
        }
        val others = cues.filter { cue -> stacked.none { it === cue } }
        return others + stacked.first().buildUpon().setText(merged).build()
    }

    private fun refreshTrackState() {
        val selectedSubtitle = tracks(C.TRACK_TYPE_TEXT).firstOrNull(::isTrackSelected)
        val videoGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        val unsupportedVideo = videoGroups.isNotEmpty() && videoGroups.none { group ->
            (0 until group.length).any { group.isTrackSupported(it) }
        }
        _state.value = _state.value.copy(
            unsupportedVideoFormat = if (unsupportedVideo) {
                videoGroups.first().getTrackFormat(0).sampleMimeType ?: "unknown"
            } else {
                null
            },
            trackRevision = _state.value.trackRevision + 1,
            externalSubtitleDelaySupported =
                selectedExternalSubtitle?.supportsDelay == true || selectedSubtitle?.supportsDelay == true,
            isExternalSubtitleActive = selectedExternalSubtitle != null,
        )
    }

    private fun buildMediaItem(uri: String): MediaItem =
        MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(
                externalSubtitles.map { subtitle ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subtitle.sourceFile))
                        .setMimeType(subtitle.mimeType)
                        .setLanguage("und")
                        .setLabel(subtitle.label)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                },
            )
            .build()

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun setMediaSource(uri: String, startPositionMs: Long? = null) {
        val source = mediaSourceFactory.createMediaSource(buildMediaItem(uri))
        if (startPositionMs == null) {
            player.setMediaSource(source)
        } else {
            player.setMediaSource(source, startPositionMs)
        }
    }

    private fun replaceCurrentMediaItem(uri: String) {
        val position = player.currentPosition.coerceAtLeast(0)
        val shouldResume = player.playWhenReady
        setMediaSource(uri, position)
        applySubtitlePreference()
        player.prepare()
        player.playWhenReady = shouldResume
    }

    private fun titleKey(): String =
    _state.value.episodeInfo?.showTitle?.let { "show:${it.lowercase()}" }
        ?: mediaFileId?.let { "file:$it" }
        ?: "uri:${currentUri.hashCode()}"

    private fun applySubtitlePreference() {
        val enabled = memory.getBoolean(
            "title:${titleKey()}:text_enabled",
            memory.getBoolean("text_enabled", _playerSettings.value.subtitlesEnabledByDefault),
        )
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .setPreferredAudioLanguage(
                memory.getString("title:${titleKey()}:audio_language", null)
                    ?: memory.getString("audio_language", null),
            )
            .setPreferredTextLanguage(
                if (externalSubtitles.isEmpty()) {
                    memory.getString("title:${titleKey()}:text_language", null)
                        ?: memory.getString("text_language", null)
                } else {
                    null
                },
            )
            .build()
    }

    private fun activateExternalSubtitle(subtitle: ExternalSubtitle) {
        selectedExternalSubtitle = subtitle
        _cues.value = emptyList()
        externalSubtitleUpdateJob?.cancel()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        _state.value = _state.value.copy(
            subtitleText = null,
            externalSubtitleDelaySupported = subtitle.supportsDelay,
            isExternalSubtitleActive = true,
            trackRevision = _state.value.trackRevision + 1,
        )
        updateExternalSubtitleText()
        externalSubtitleUpdateJob = viewModelScope.launch {
            while (selectedExternalSubtitle === subtitle) {
                delay(if (player.isPlaying) 50L else 250L)
                updateExternalSubtitleText()
            }
        }
    }

    private fun deactivateExternalSubtitle() {
        selectedExternalSubtitle = null
        externalSubtitleUpdateJob?.cancel()
        externalSubtitleUpdateJob = null
        _externalSubtitleText.value = null
        _state.value = _state.value.copy(
            subtitleText = null,
            externalSubtitleDelaySupported = false,
            isExternalSubtitleActive = false,
            trackRevision = _state.value.trackRevision + 1,
        )
    }

    private fun updateExternalSubtitleText() {
        val subtitle = selectedExternalSubtitle ?: return
        val text = SubtitleTiming.textAt(
            cues = subtitle.cues,
            positionMs = player.currentPosition.coerceAtLeast(0),
            offsetMs = _state.value.subtitleDelayMs,
        )
        if (_externalSubtitleText.value != text) _externalSubtitleText.value = text
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs == C.TIME_UNSET || durationMs <= 0) return "Unknown"
        val totalSeconds = durationMs / 1_000
        return "%d:%02d:%02d".format(totalSeconds / 3_600, (totalSeconds % 3_600) / 60, totalSeconds % 60)
    }

    private fun formatFileSize(sizeBytes: Long): String =
        when {
            sizeBytes >= 1_000_000_000 -> "%.2f GB".format(sizeBytes / 1_000_000_000.0)
            sizeBytes >= 1_000_000 -> "%.1f MB".format(sizeBytes / 1_000_000.0)
            sizeBytes >= 1_000 -> "%.1f KB".format(sizeBytes / 1_000.0)
            else -> "$sizeBytes B"
        }

    override fun onCleared() {
        persistenceJob?.cancel()
        externalSubtitleUpdateJob?.cancel()
        sleepJob?.cancel()
        partyBridge.stop()
        player.removeListener(listener)
        voiceEqualizer?.release()
        loudnessEnhancer?.release()
        decoderManager.detach()
        player.release()
        synchronized(subtitleCacheFiles) {
            subtitleCacheFiles.distinct().forEach(File::delete)
            subtitleCacheFiles.clear()
        }
        super.onCleared()
    }

    private var autoRetryCount = 0
    private var lastAutoRetryAt = 0L

    private fun retryAutomatically(error: PlaybackException): Boolean {
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> return false
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoRetryAt > 30_000) autoRetryCount = 0
        if (autoRetryCount >= 2) return false
        autoRetryCount++
        lastAutoRetryAt = now
        val uri = currentUri
        viewModelScope.launch {
            delay(300)
            if (currentUri == uri) retry()
        }
        return true
    }

    private fun resetDecoderFallbacks() {
        autoRetryCount = 0
        videoFallbackUsed = false
        audioFallbackUsed = false
        decoderManager.selectVideoDecoder(DecoderMode.AUTO)
        decoderManager.selectAudioDecoder(DecoderMode.AUTO)
    }

    /**
     * MediaCodec fallback only covers decoder initialisation. If a hardware decoder fails
     * at runtime, retry once with the bundled FFmpeg decoder from the current position.
     */
    private fun retryWithFfmpeg(error: PlaybackException): Boolean {
        val decoderFailure = when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
            else -> false
        }
        if (!decoderFailure) return false
        // First runtime failure: let retryAutomatically() try the same decoder again
        if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED &&
            SystemClock.elapsedRealtime() - lastAutoRetryAt > 30_000
        ) return false
        val mimeType = (error as? ExoPlaybackException)?.rendererFormat?.sampleMimeType
            ?: return false
        val switched = when {
            MimeTypes.isVideo(mimeType) && !videoFallbackUsed &&
                decoderManager.videoMode != DecoderMode.FFMPEG -> {
                videoFallbackUsed = true
                decoderManager.selectVideoDecoder(DecoderMode.FFMPEG)
                true
            }
            MimeTypes.isAudio(mimeType) && !audioFallbackUsed &&
                decoderManager.audioMode != DecoderMode.FFMPEG -> {
                audioFallbackUsed = true
                decoderManager.selectAudioDecoder(DecoderMode.FFMPEG)
                true
            }
            else -> false
        }
        if (!switched) return false
        _state.value = _state.value.copy(error = null)
        player.prepare()
        return true
    }

    private companion object {
        const val MAX_SUBTITLE_FILE_BYTES = 10L * 1024 * 1024

        fun buildLoadControl(): DefaultLoadControl {
            // Buffers live on the Java heap. Media3's fixed ~137 MB cap is risky on small heaps
            // and wasteful elsewhere, so scale it with the heap this device grants the app.
            val targetBytes = (Runtime.getRuntime().maxMemory() / 6)
                .coerceIn(32L * 1024 * 1024, 128L * 1024 * 1024)
                .toInt()
            return DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 30_000,
                    /* maxBufferMs = */ 50_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000,
                )
                .setTargetBufferBytes(targetBytes)
                .build()
        }
    }
}
