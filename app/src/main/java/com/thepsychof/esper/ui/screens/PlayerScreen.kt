package com.thepsychof.esper.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.PlaybackQueueItem
import com.thepsychof.esper.data.PlayerSettings
import com.thepsychof.esper.data.PlaybackStatus
import com.thepsychof.esper.data.WatchState
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequest
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.PlayerViewModel
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val playbackSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private enum class TrackDialog { AUDIO, SUBTITLES }
private enum class PlayerGesture { SEEK, BRIGHTNESS, VOLUME }
private enum class ScreenFitMode(val label: String, val zoom: Float = 1f) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom", 1.18f),
    STRETCH("Stretch");

    val key: String get() = name.lowercase()

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: FIT
    }
}
private enum class SubtitleSize(val label: String, val textSizeSp: Float) {
    SMALL("Small", 18f),
    MEDIUM("Medium", 23f),
    LARGE("Large", 29f);

    companion object {
        fun fromSize(size: Float) = entries.minBy { abs(it.textSizeSp - size) }
    }
}

private data class GestureFeedback(
    val label: String,
    val progress: Float? = null,
)

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
fun PlayerScreen(
    uri: String,
    title: String,
    mediaFileId: Long?,
    onBack: () -> Unit,
    onPlayNext: (MediaFile) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val latestState by rememberUpdatedState(state)
    val screenshotScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxMusicVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var videoSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }
    var screenshotMessage by remember { mutableStateOf<String?>(null) }
    var screenshotInProgress by remember { mutableStateOf(false) }
    var screenshotFailed by remember { mutableStateOf(false) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var screenFitMode by rememberSaveable(uri, playerSettings.defaultFitMode) {
        mutableStateOf(ScreenFitMode.fromKey(playerSettings.defaultFitMode))
    }
    var pinchScale by rememberSaveable { mutableFloatStateOf(1f) }
    var subtitleSize by rememberSaveable(playerSettings.subtitleFontSizeSp) {
        mutableStateOf(SubtitleSize.fromSize(playerSettings.subtitleFontSizeSp))
    }
    var showMoreOptions by remember { mutableStateOf(false) }
    var showTrackDialog by remember { mutableStateOf<TrackDialog?>(null) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showFitDialog by remember { mutableStateOf(false) }
    var showSubtitleStyleDialog by remember { mutableStateOf(false) }
    var showPlayerSettingsDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var externalSubtitleError by remember { mutableStateOf<String?>(null) }
    var interactionRevision by remember { mutableIntStateOf(0) }
    var gestureInProgress by remember { mutableStateOf(false) }
    var gestureMode by remember { mutableStateOf<PlayerGesture?>(null) }
    var gestureFeedback by remember { mutableStateOf<GestureFeedback?>(null) }
    var dragStartPosition by remember { mutableLongStateOf(0L) }
    var seekTarget by remember { mutableLongStateOf(0L) }
    var dragStartBrightness by remember { mutableFloatStateOf(0.5f) }
    var dragStartVolume by remember { mutableFloatStateOf(0f) }
    var dragDistanceY by remember { mutableFloatStateOf(0f) }
    var sliderPosition by remember { mutableStateOf<Long?>(null) }
    var autoAdvanceCancelled by remember { mutableStateOf(false) }
    var nextCountdown by remember(playerSettings.nextEpisodeCountdownSeconds) {
        mutableIntStateOf(playerSettings.nextEpisodeCountdownSeconds)
    }
    var showRemainingTime by rememberSaveable { mutableStateOf(false) }
    val seekInteraction = remember { MutableInteractionSource() }
    val isSeeking by seekInteraction.collectIsPressedAsState()
    val originalBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    val hadKeepScreenOn = remember(activity) {
        activity?.window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
    }

    fun markInteraction() {
        controlsVisible = true
        interactionRevision++
    }

    fun playMedia(mediaFile: MediaFile) {
        viewModel.persistPosition { onPlayNext(mediaFile) }
    }

    fun captureScreenshot() {
        if (screenshotInProgress) return
        val surface = videoSurfaceView
        if (surface == null) {
            screenshotFailed = true
            screenshotMessage = "The video frame is not ready to capture."
            return
        }
        val width = state.videoWidth.takeIf { it > 0 } ?: surface.width
        val height = state.videoHeight.takeIf { it > 0 } ?: surface.height
        screenshotInProgress = true
        screenshotMessage = null
        screenshotScope.launch {
            try {
                val bitmap = captureVideoFrame(surface, width, height)
                try {
                    saveScreenshot(context, bitmap)
                } finally {
                    bitmap.recycle()
                }
                screenshotFailed = false
                screenshotMessage = "Screenshot saved to Pictures/Esper."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                screenshotFailed = true
                screenshotMessage = error.message ?: "Could not save the screenshot."
            } finally {
                screenshotInProgress = false
            }
        }
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            captureScreenshot()
        } else {
            screenshotFailed = true
            screenshotMessage = "Storage permission is required to save screenshots."
        }
    }

    fun requestScreenshot() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            captureScreenshot()
        }
    }

    val controlsDisplayed = !locked && controlsVisible

    fun seekBy(deltaMs: Long) {
        val duration = latestState.durationMs
        val target = (latestState.positionMs + deltaMs).coerceAtLeast(0)
            .let { if (duration > 0) it.coerceAtMost(duration) else it }
        viewModel.seekTo(target)
        gestureFeedback = GestureFeedback(
            label = "${if (deltaMs < 0) "−" else "+"} ${formatTime(abs(deltaMs))}",
        )
    }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selectedUri ->
        if (selectedUri != null) {
            val label = getDisplayName(context, selectedUri)
            val mimeType = getSubtitleMimeType(context, selectedUri)
            if (mimeType == null) {
                externalSubtitleError = "This subtitle format is not supported."
                showTrackDialog = TrackDialog.SUBTITLES
            } else {
                viewModel.addExternalSubtitle(selectedUri.toString(), mimeType, label)
                externalSubtitleError = null
                showTrackDialog = TrackDialog.SUBTITLES
            }
        }
        markInteraction()
    }

    LaunchedEffect(uri, mediaFileId) {
        autoAdvanceCancelled = false
    locked = false
    pinchScale = 1f
        viewModel.open(uri, mediaFileId)
    }
    LaunchedEffect(
        state.isPlaying,
        state.isEnded,
        controlsVisible,
        interactionRevision,
        isSeeking,
        gestureInProgress,
        showMoreOptions,
        showTrackDialog,
        showSpeedDialog,
        showFitDialog,
        showSubtitleStyleDialog,
        showPlayerSettingsDialog,
        showQueueSheet,
        showInfoDialog,
        playerSettings.autoHideSeconds,
        locked,
    ) {
        if (controlsVisible && !isSeeking && !gestureInProgress &&
            !showMoreOptions && showTrackDialog == null && !showSpeedDialog &&
            !showFitDialog && !showSubtitleStyleDialog && !showPlayerSettingsDialog &&
            !showQueueSheet && !showInfoDialog && !state.isEnded && !locked
        ) {
            delay(playerSettings.autoHideSeconds * 1_000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(screenshotMessage) {
        if (screenshotMessage != null) {
            delay(2_500)
            screenshotMessage = null
        }
    }
    LaunchedEffect(gestureFeedback, gestureInProgress) {
        if (gestureFeedback != null && !gestureInProgress) {
            delay(1_100)
            gestureFeedback = null
        }
    }
    LaunchedEffect(state.durationMs, state.positionMs, state.nextEpisode) {
        val next = state.nextEpisode ?: return@LaunchedEffect
        val remaining = state.durationMs - state.positionMs
        if (!state.isEnded && remaining in 1..15_000) {
            controlsVisible = true
        }
    }
    LaunchedEffect(
        state.isEnded,
        state.nextEpisode,
        autoAdvanceCancelled,
        playerSettings.autoPlayNextEpisode,
        playerSettings.nextEpisodeCountdownSeconds,
    ) {
        if (!state.isEnded) return@LaunchedEffect
        controlsVisible = true
        val next = state.nextEpisode
        if (next != null && playerSettings.autoPlayNextEpisode && !autoAdvanceCancelled) {
            nextCountdown = playerSettings.nextEpisodeCountdownSeconds
            repeat(playerSettings.nextEpisodeCountdownSeconds) {
                delay(1_000)
                nextCountdown--
            }
            if (!autoAdvanceCancelled && latestState.isEnded) playMedia(next)
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.persistPosition()
                viewModel.player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.persistPosition()
        }
    }
    LaunchedEffect(fullscreen, activity, playerSettings.orientationMode) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            activity.requestedOrientation = when (playerSettings.orientationMode) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = when (playerSettings.orientationMode) {
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (window != null && hadKeepScreenOn != true) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    DisposableEffect(activity) {
        onDispose {
            val window = activity?.window
            if (window != null) {
                val attributes = window.attributes
                attributes.screenBrightness = originalBrightness
                window.attributes = attributes
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            if (activity?.isChangingConfigurations != true) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    BackHandler {
        when {
            fullscreen -> {
                fullscreen = false
                markInteraction()
            }
            else -> viewModel.persistPosition(onBack)
        }
    }

    BoxWithConstraints(
        modifier.fillMaxSize().background(Color.Black).clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val compact = maxHeight < 500.dp
        val videoAspect = if (state.videoWidth > 0 && state.videoHeight > 0) {
            state.videoWidth.toFloat() * state.videoPixelRatio / state.videoHeight
        } else 0f
        var surfaceWidth = maxWidth
        var surfaceHeight = maxHeight
        if (videoAspect > 0f && maxWidth > 0.dp && maxHeight > 0.dp) {
            val boundsAspect = maxWidth.value / maxHeight.value
            when (screenFitMode) {
                ScreenFitMode.FIT -> {
                    if (videoAspect > boundsAspect) {
                        surfaceHeight = maxWidth / videoAspect
                    } else {
                        surfaceWidth = maxHeight * videoAspect
                    }
                }
                ScreenFitMode.FILL, ScreenFitMode.ZOOM -> {
                    if (videoAspect > boundsAspect) {
                        surfaceWidth = maxHeight * videoAspect
                    } else {
                        surfaceHeight = maxWidth / videoAspect
                    }
                }
                ScreenFitMode.STRETCH -> Unit
            }
            surfaceWidth *= screenFitMode.zoom * pinchScale
            surfaceHeight *= screenFitMode.zoom * pinchScale
        }
        if (uri.isBlank()) {
            Text("No video was selected.", color = EsperColors.Text)
            return@BoxWithConstraints
        }

        AndroidView(
            factory = { viewContext ->
                SurfaceView(viewContext).also {
                    videoSurfaceView = it
                    viewModel.player.setVideoSurfaceView(it)
                }
            },
            update = { viewModel.player.setVideoSurfaceView(it) },
            onRelease = {
                viewModel.player.clearVideoSurfaceView(it)
                if (videoSurfaceView === it) videoSurfaceView = null
            },
            modifier = Modifier.width(surfaceWidth).height(surfaceHeight),
        )

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(
                    viewModel,
                    locked,
                    playerSettings.brightnessGesturesEnabled,
                    playerSettings.volumeGesturesEnabled,
                    playerSettings.doubleTapSeekSeconds,
                ) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val start = down.position
                        dragStartPosition = latestState.positionMs
                        seekTarget = dragStartPosition
                        dragStartVolume =
                            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                maxMusicVolume
                        dragStartBrightness = activity?.window?.attributes?.screenBrightness
                            ?.takeIf { it >= 0f } ?: 0.5f
                        dragDistanceY = 0f
                        var dragging = false
                        var pinching = false
                        var previousPinchDistance = 0f
                        var anyPressed: Boolean
                        gestureMode = null

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            anyPressed = pressed.isNotEmpty()
                            if (pressed.size >= 2 && !locked) {
                                val first = pressed[0].position
                                val second = pressed[1].position
                                val distanceX = first.x - second.x
                                val distanceY = first.y - second.y
                                val distance = sqrt(distanceX * distanceX + distanceY * distanceY)
                                if (!pinching) {
                                    pinching = true
                                    dragging = false
                                    gestureMode = null
                                    gestureInProgress = true
                                    markInteraction()
                                } else if (previousPinchDistance > 0f) {
                                    val zoom = distance / previousPinchDistance
                                    if (zoom.isFinite() && zoom != 1f) {
                                        pinchScale = (pinchScale * zoom).coerceIn(1f, 3f)
                                        controlsVisible = true
                                        gestureFeedback =
                                            GestureFeedback("Zoom ${(pinchScale * 100).roundToInt()}%")
                                        interactionRevision++
                                    }
                                }
                                previousPinchDistance = distance
                                event.changes.forEach { it.consume() }
                            } else if (pressed.size == 1 && !pinching && !locked) {
                                val change = pressed.first()
                                val total = change.position - start
                                if (!dragging && total.getDistance() > viewConfiguration.touchSlop) {
                                    dragging = true
                                    gestureInProgress = true
                                    gestureMode = when {
                                        abs(total.x) >= abs(total.y) -> PlayerGesture.SEEK
                                        start.x < size.width / 2f &&
                                            playerSettings.brightnessGesturesEnabled -> PlayerGesture.BRIGHTNESS
                                        start.x >= size.width / 2f &&
                                            playerSettings.volumeGesturesEnabled -> PlayerGesture.VOLUME
                                        else -> null
                                    }
                                    markInteraction()
                                }
                                if (dragging) {
                                    val amount = change.positionChange()
                                    when (gestureMode) {
                                        PlayerGesture.SEEK -> {
                                            seekTarget = (seekTarget + (amount.x * 120).toLong())
                                                .coerceIn(
                                                    0,
                                                    latestState.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE,
                                                )
                                            val difference = seekTarget - dragStartPosition
                                            gestureFeedback = GestureFeedback(
                                                "${if (difference < 0) "−" else "+"} " +
                                                    "${formatTime(abs(difference))} · ${formatTime(seekTarget)}",
                                            )
                                        }
                                        PlayerGesture.BRIGHTNESS -> {
                                            dragDistanceY += amount.y
                                            val value = (dragStartBrightness - dragDistanceY / size.height)
                                                .coerceIn(0f, 1f)
                                            activity?.window?.let { window ->
                                                val attributes = window.attributes
                                                attributes.screenBrightness = value
                                                window.attributes = attributes
                                            }
                                            gestureFeedback = GestureFeedback(
                                                "Brightness ${(value * 100).roundToInt()}%",
                                                value,
                                            )
                                        }
                                        PlayerGesture.VOLUME -> {
                                            dragDistanceY += amount.y
                                            val value = (dragStartVolume - dragDistanceY / size.height)
                                                .coerceIn(0f, 1f)
                                            audioManager.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                (value * maxMusicVolume).roundToInt(),
                                                0,
                                            )
                                            gestureFeedback = GestureFeedback(
                                                "Volume ${(value * 100).roundToInt()}%",
                                                value,
                                            )
                                        }
                                        else -> Unit
                                    }
                                    change.consume()
                                }
                            }
                        } while (anyPressed)

                        if (dragging && gestureMode == PlayerGesture.SEEK) {
                            viewModel.seekTo(seekTarget)
                        }
                        if (dragging || pinching) {
                            gestureInProgress = false
                            gestureMode = null
                            markInteraction()
                        }
                    }
                }
                .pointerInput(viewModel, locked, playerSettings.doubleTapSeekSeconds) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            if (locked) return@detectTapGestures
                            markInteraction()
                            when {
                                offset.x < size.width / 3f ->
                                    seekBy(-playerSettings.doubleTapSeekSeconds * 1_000L)
                                offset.x > size.width * 2f / 3f ->
                                    seekBy(playerSettings.doubleTapSeekSeconds * 1_000L)
                                else -> {
                                    viewModel.togglePlayback()
                                    gestureFeedback = GestureFeedback(
                                        if (latestState.isPlaying) "Paused" else "Playing",
                                    )
                                }
                            }
                        },
                        onTap = {
                            if (locked) return@detectTapGestures
                            controlsVisible = !controlsVisible
                            interactionRevision++
                        },
                    )
                },
        )

        AnimatedVisibility(
            visible = controlsDisplayed,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerControlsOverlay(
                hasLibraryItem = mediaFileId != null,
                title = state.episodeInfo?.showTitle ?: state.mediaTitle ?: title,
                episodeLine = state.episodeInfo?.let(::episodeLine),
                isTvEpisode = state.episodeInfo != null,
                statePosition = state.positionMs,
                duration = state.durationMs,
                playing = state.isPlaying,
                ended = state.isEnded,
                previousEpisode = state.previousEpisode,
                nextEpisode = state.nextEpisode,
                playbackQueue = state.playbackQueue,
                autoAdvanceCancelled = autoAdvanceCancelled,
                autoPlayNextEpisode = playerSettings.autoPlayNextEpisode,
                nextCountdown = nextCountdown,
                seekSeconds = playerSettings.doubleTapSeekSeconds,
                speed = state.playbackSpeed,
                status = state.status,
                compact = compact,
                fullscreen = fullscreen,
                moreExpanded = showMoreOptions,
                subtitleSize = subtitleSize,
                showRemainingTime = showRemainingTime,
                seekInteraction = seekInteraction,
                sliderPosition = sliderPosition ?: state.positionMs,
                fitMode = screenFitMode,
                onBack = {
                    markInteraction()
                    when {
                        fullscreen -> fullscreen = false
                        else -> viewModel.persistPosition(onBack)
                    }
                },
                onMoreClick = {
                    markInteraction()
                    showMoreOptions = true
                },
                onMoreDismiss = { showMoreOptions = false },
                onPlayPause = {
                    markInteraction()
                    viewModel.togglePlayback()
                },
                onSeekTo = {
                    sliderPosition = it
                    markInteraction()
                },
                onSeekFinished = {
                    sliderPosition?.let(viewModel::seekTo)
                    sliderPosition = null
                    markInteraction()
                },
                onRewind = {
                    markInteraction()
                    seekBy(-playerSettings.doubleTapSeekSeconds * 1_000L)
                },
                onForward = {
                    markInteraction()
                    seekBy(playerSettings.doubleTapSeekSeconds * 1_000L)
                },
                onPrevious = {
                    state.previousEpisode?.let(::playMedia)
                },
                onSpeed = {
                    markInteraction()
                    showSpeedDialog = true
                },
                onAudio = {
                    markInteraction()
                    showTrackDialog = TrackDialog.AUDIO
                },
                onSubtitles = {
                    markInteraction()
                    externalSubtitleError = null
                    showTrackDialog = TrackDialog.SUBTITLES
                },
                onNext = {
                    state.nextEpisode?.let(::playMedia)
                },
                onToggleFullscreen = {
                    fullscreen = !fullscreen
                    markInteraction()
                },
                onOpenSpeed = { showSpeedDialog = true },
                onOpenTracks = { showTrackDialog = it },
                onOpenFit = { showFitDialog = true },
                onOpenSubtitleStyle = { showSubtitleStyleDialog = true },
                onOpenInfo = { showInfoDialog = true },
                onOpenSettings = { showPlayerSettingsDialog = true },
                onOpenQueue = { showQueueSheet = true },
                onSetWatchState = viewModel::setManualStatus,
                onCancelAutoAdvance = { autoAdvanceCancelled = true },
                onToggleLock = {
                    locked = true
                    controlsVisible = false
                    showMoreOptions = false
                },
                onToggleRemainingTime = { showRemainingTime = !showRemainingTime },
                onMoreInteraction = ::markInteraction,
                onScreenshot = {
                    markInteraction()
                    requestScreenshot()
                },
            )
        }

        if (!state.isReady || state.error != null) {
            Surface(
                modifier = Modifier.align(Alignment.Center).offset(y = (-112).dp).padding(20.dp),
                color = EsperColors.Background.copy(alpha = 0.82f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.error == null) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = EsperColors.Cyan,
                            strokeWidth = 2.dp,
                        )
                    }
                    Text(
                        state.error ?: "Preparing video…",
                        color = if (state.error == null) EsperColors.Text else EsperColors.Error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (state.error != null) {
                        TextButton(onClick = viewModel::retry) {
                            Text("Retry", color = EsperColors.Cyan)
                        }
                    }
                }
            }
        }

        if (locked) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
                color = EsperColors.Background.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50),
            ) {
                TextButton(
                    onClick = {
                        locked = false
                        markInteraction()
                    },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    EsperIcon(EsperGlyph.UNLOCK, "Unlock player controls", Modifier.size(18.dp), EsperColors.Cyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Tap to unlock", color = EsperColors.Text)
                }
            }
        }

        PlayerSubtitleOverlay(
            mediaSubtitleText = state.subtitleText,
            externalSubtitleText = viewModel.externalSubtitleText,
            useExternalSubtitle = state.isExternalSubtitleActive,
            bottomPadding = maxOf(
                maxHeight * playerSettings.subtitleVerticalPosition,
                if (controlsDisplayed) {
                    if (compact) 170.dp else 200.dp
                } else {
                    12.dp
                },
            ),
            settings = playerSettings,
            subtitleSize = subtitleSize,
        )

        gestureFeedback?.let { feedback ->
            Surface(
                modifier = Modifier.align(Alignment.Center).offset(y = (-112).dp).padding(20.dp),
                color = EsperColors.Background.copy(alpha = 0.82f),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    Modifier.width(220.dp).padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(feedback.label, color = EsperColors.Text, style = MaterialTheme.typography.titleMedium)
                    feedback.progress?.let { progress ->
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = EsperColors.Cyan,
                            trackColor = EsperColors.SurfaceHigh,
                        )
                    }
                }
            }
        }

        screenshotMessage?.let { message ->
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(
                    bottom = if (controlsDisplayed) {
                        if (compact) 150.dp else 175.dp
                    } else {
                        24.dp
                    },
                ),
                color = EsperColors.Background.copy(alpha = 0.88f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    message,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = if (screenshotFailed) EsperColors.Error else EsperColors.Text,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }

    showTrackDialog?.let { dialog ->
        val trackType = if (dialog == TrackDialog.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        val tracks = remember(state.trackRevision, trackType) { viewModel.tracks(trackType) }
        AlertDialog(
            onDismissRequest = { showTrackDialog = null },
            title = { Text(if (dialog == TrackDialog.AUDIO) "Audio tracks" else "Subtitles") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (dialog == TrackDialog.SUBTITLES) {
                        TrackChoice(
                            label = "Subtitles off",
                            selected = tracks.none(viewModel::isTrackSelected),
                            onClick = {
                                viewModel.disableTrackType(C.TRACK_TYPE_TEXT)
                                showTrackDialog = null
                            },
                        )
                        TextButton(
                            onClick = {
                                showTrackDialog = null
                                subtitlePicker.launch(arrayOf("text/*", "application/*"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Add external subtitle file")
                        }
                        (externalSubtitleError ?: state.externalSubtitleError)?.let {
                            Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.externalSubtitleDelaySupported) {
                            Text(
                                "Delay ${playerSettings.subtitleDelayMs} ms",
                                color = EsperColors.Text,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        viewModel.setSubtitleDelay(playerSettings.subtitleDelayMs - 250)
                                    },
                                ) { Text("−250 ms") }
                                TextButton(onClick = { viewModel.setSubtitleDelay(0) }) { Text("Reset") }
                                TextButton(
                                    onClick = {
                                        viewModel.setSubtitleDelay(playerSettings.subtitleDelayMs + 250)
                                    },
                                ) { Text("+250 ms") }
                            }
                        } else {
                            Text(
                                "Subtitle delay is available for selected external SRT and WebVTT tracks.",
                                color = EsperColors.Muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (tracks.isEmpty()) {
                        Text(
                            if (dialog == TrackDialog.AUDIO) "No selectable audio tracks are available."
                            else "No embedded subtitle tracks are available.",
                            color = EsperColors.Muted,
                        )
                    }
                    tracks.forEach { track ->
                        TrackChoice(
                            label = track.label,
                            selected = viewModel.isTrackSelected(track),
                            onClick = {
                                viewModel.selectTrack(track)
                                showTrackDialog = null
                            },
                            details = track.details,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTrackDialog = null }) { Text("Done") }
            },
        )
    }

    if (showSpeedDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Playback speed") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                ) {
                    playbackSpeeds.forEach { speed ->
                        TrackChoice(
                            label = "${speed}×",
                            selected = state.playbackSpeed == speed,
                            onClick = {
                                viewModel.setPlaybackSpeed(speed)
                                showSpeedDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) { Text("Done") }
            },
        )
    }

    if (showFitDialog) {
        AlertDialog(
            onDismissRequest = { showFitDialog = false },
            title = { Text("Screen fit") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column {
                    ScreenFitMode.entries.forEach { mode ->
                        TrackChoice(
                            label = mode.label,
                            selected = screenFitMode == mode,
                            onClick = {
                                screenFitMode = mode
                                pinchScale = 1f
                                viewModel.updatePlayerSettings { it.copy(defaultFitMode = mode.key) }
                                showFitDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFitDialog = false }) { Text("Done") }
            },
        )
    }

    if (showSubtitleStyleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleStyleDialog = false },
            title = { Text("Subtitle appearance") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SettingsChoiceRow(
                        title = "Text size",
                        options = SubtitleSize.entries.map { it.textSizeSp to it.label },
                        selected = playerSettings.subtitleFontSizeSp,
                        onSelect = { size ->
                            subtitleSize = SubtitleSize.fromSize(size)
                            viewModel.updatePlayerSettings { it.copy(subtitleFontSizeSp = size) }
                        },
                    )
                    SettingsChoiceRow(
                        title = "Text color",
                        options = listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan"),
                        selected = playerSettings.subtitleTextColor,
                        onSelect = { color ->
                            viewModel.updatePlayerSettings { it.copy(subtitleTextColor = color) }
                        },
                    )
                    Text(
                        "Background opacity · ${(playerSettings.subtitleBackgroundOpacity * 100).roundToInt()}%",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = playerSettings.subtitleBackgroundOpacity,
                        onValueChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(subtitleBackgroundOpacity = value) }
                        },
                        valueRange = 0f..0.9f,
                        colors = playerSliderColors(),
                    )
                    SettingsToggleRow(
                        "Text shadow",
                        playerSettings.subtitleShadowEnabled,
                    ) { enabled ->
                        viewModel.updatePlayerSettings { it.copy(subtitleShadowEnabled = enabled) }
                    }
                    Text(
                        "Vertical position · ${(playerSettings.subtitleVerticalPosition * 100).roundToInt()}%",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = playerSettings.subtitleVerticalPosition,
                        onValueChange = { value ->
                            viewModel.updatePlayerSettings { it.copy(subtitleVerticalPosition = value) }
                        },
                        valueRange = 0.05f..0.45f,
                        colors = playerSliderColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSubtitleStyleDialog = false }) { Text("Done") }
            },
        )
    }

    if (showPlayerSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showPlayerSettingsDialog = false },
            title = { Text("Player settings") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                PlayerSettingsPanel(
                    settings = playerSettings,
                    subtitleDelaySupported = state.externalSubtitleDelaySupported,
                    onUpdate = viewModel::updatePlayerSettings,
                    onSubtitleDelay = viewModel::setSubtitleDelay,
                )
            },
            confirmButton = {
                TextButton(onClick = { showPlayerSettingsDialog = false }) { Text("Done") }
            },
        )
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = EsperColors.Surface,
            contentColor = EsperColors.Text,
        ) {
            PlaybackQueueContent(
                queue = state.playbackQueue,
                isTvEpisode = state.episodeInfo != null,
                currentMediaFileId = mediaFileId,
                onSelect = { item ->
                    showQueueSheet = false
                    if (item.mediaFile.id != mediaFileId) playMedia(item.mediaFile)
                },
            )
        }
    }

    if (showInfoDialog) {
        val info = remember(state.trackRevision, state.playbackSpeed, state.positionMs, state.durationMs) {
            viewModel.playbackInformation()
        }
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Playback information") },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        state.episodeInfo?.showTitle ?: state.mediaTitle ?: title,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    info.forEach { Text(it, color = EsperColors.Muted) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) { Text("Done") }
            },
        )
    }

}

@Composable
private fun PlayerSubtitleOverlay(
    mediaSubtitleText: String?,
    externalSubtitleText: StateFlow<String?>,
    useExternalSubtitle: Boolean,
    bottomPadding: Dp,
    settings: PlayerSettings,
    subtitleSize: SubtitleSize,
) {
    val externalText by externalSubtitleText.collectAsStateWithLifecycle()
    val subtitle = if (useExternalSubtitle) externalText else mediaSubtitleText
    subtitle?.takeIf(String::isNotBlank)?.let {
        Box(Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(
                    start = 24.dp,
                    end = 24.dp,
                    bottom = bottomPadding,
                ),
                color = Color.Black.copy(alpha = settings.subtitleBackgroundOpacity),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = subtitleColor(settings.subtitleTextColor),
                    fontSize = subtitleSize.textSizeSp.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(
                        shadow = if (settings.subtitleShadowEnabled) {
                            Shadow(Color.Black, Offset(1f, 2f), 3f)
                        } else {
                            null
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun PlayerControlsOverlay(
    hasLibraryItem: Boolean,
    title: String,
    episodeLine: String?,
    isTvEpisode: Boolean,
    statePosition: Long,
    duration: Long,
    playing: Boolean,
    ended: Boolean,
    previousEpisode: MediaFile?,
    nextEpisode: MediaFile?,
    playbackQueue: List<PlaybackQueueItem>,
    autoPlayNextEpisode: Boolean,
    autoAdvanceCancelled: Boolean,
    nextCountdown: Int,
    seekSeconds: Int,
    speed: Float,
    status: PlaybackStatus?,
    compact: Boolean,
    fullscreen: Boolean,
    moreExpanded: Boolean,
    subtitleSize: SubtitleSize,
    showRemainingTime: Boolean,
    seekInteraction: MutableInteractionSource,
    sliderPosition: Long,
    fitMode: ScreenFitMode,
    onBack: () -> Unit,
    onMoreClick: () -> Unit,
    onMoreDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onPrevious: () -> Unit,
    onSpeed: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenTracks: (TrackDialog) -> Unit,
    onOpenFit: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQueue: () -> Unit,
    onSetWatchState: (WatchState) -> Unit,
    onCancelAutoAdvance: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleRemainingTime: () -> Unit,
    onMoreInteraction: () -> Unit,
    onScreenshot: () -> Unit,
) {
    val remaining = (duration - statePosition).coerceAtLeast(0)
    val nextQueueItem = playbackQueue.firstOrNull { it.mediaFile.id == nextEpisode?.id }
    val nextEpisodeLabel = nextQueueItem?.subtitle
        ?: nextEpisode?.displayName?.substringBeforeLast('.')
    val watchState = when {
        status == null -> WatchState.NONE
        status.isWatched -> WatchState.FINISHED
        else -> WatchState.ACTIVE
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(150.dp).background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.35f), Color.Transparent),
                ),
            ),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (compact) 190.dp else 220.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f), Color.Black.copy(alpha = 0.9f)),
                    ),
                ),
        )

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                EsperIcon(EsperGlyph.BACK, "Back", Modifier.size(24.dp), EsperColors.Text)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = EsperColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    episodeLine ?: "LOCAL PLAYBACK",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (episodeLine == null) EsperColors.Cyan else EsperColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleLock) {
                EsperIcon(EsperGlyph.LOCK, "Lock player controls", Modifier.size(21.dp), EsperColors.Text)
            }
            IconButton(onClick = onScreenshot) {
                EsperIcon(
                    EsperGlyph.SCREENSHOT,
                    "Save video screenshot",
                    Modifier.size(22.dp),
                    EsperColors.Text,
                )
            }
            Box {
                IconButton(onClick = onMoreClick) {
                    EsperIcon(EsperGlyph.MORE, "More playback options", Modifier.size(24.dp), EsperColors.Text)
                }
                DropdownMenu(expanded = moreExpanded, onDismissRequest = onMoreDismiss) {
                    DropdownMenuItem(
                        text = { Text("Playback speed · ${speed}×") },
                        onClick = { onMoreDismiss(); onOpenSpeed(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Audio tracks") },
                        onClick = { onMoreDismiss(); onOpenTracks(TrackDialog.AUDIO); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Subtitles") },
                        onClick = { onMoreDismiss(); onOpenTracks(TrackDialog.SUBTITLES); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Subtitle appearance · ${subtitleSize.label}") },
                        onClick = { onMoreDismiss(); onOpenSubtitleStyle(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Screen fit · ${fitMode.label}") },
                        onClick = { onMoreDismiss(); onOpenFit(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Playback information") },
                        onClick = { onMoreDismiss(); onOpenInfo(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Player settings") },
                        onClick = { onMoreDismiss(); onOpenSettings(); onMoreInteraction() },
                    )
                    if (hasLibraryItem) {
                        DropdownMenuItem(
                            text = {
                                Text(if (watchState == WatchState.FINISHED) "Mark unwatched" else "Mark watched")
                            },
                            onClick = {
                                onSetWatchState(
                                    if (watchState == WatchState.FINISHED) WatchState.NONE else WatchState.FINISHED,
                                )
                                onMoreDismiss()
                                onMoreInteraction()
                            },
                        )
                    }
                    if (nextEpisode != null) {
                        DropdownMenuItem(
                            text = { Text("Next episode") },
                            onClick = { onMoreDismiss(); onNext(); onMoreInteraction() },
                        )
                    }
                }
            }
            IconButton(onClick = onToggleFullscreen) {
                EsperIcon(
                    if (fullscreen) EsperGlyph.EXIT_FULLSCREEN else EsperGlyph.FULLSCREEN,
                    if (fullscreen) "Exit fullscreen" else "Fullscreen",
                    Modifier.size(22.dp),
                    EsperColors.Text,
                )
            }
        }

        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (previousEpisode != null) {
                CenterTransportButton(
                    glyph = EsperGlyph.PREVIOUS,
                    label = "Previous episode",
                    onClick = onPrevious,
                    size = if (compact) 44.dp else 48.dp,
                )
            }
            CenterTransportButton(
                glyph = EsperGlyph.REWIND,
                label = "Rewind $seekSeconds seconds",
                onClick = onRewind,
                seconds = seekSeconds,
                size = if (compact) 52.dp else 58.dp,
            )
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(if (compact) 48.dp else 54.dp)
                    .clip(CircleShape).background(EsperColors.Cyan.copy(alpha = 0.78f)),
            ) {
                EsperIcon(
                    if (playing && !ended) EsperGlyph.PAUSE else EsperGlyph.PLAY,
                    if (playing && !ended) "Pause" else "Play",
                    Modifier.size(25.dp),
                    EsperColors.Text,
                )
            }
            CenterTransportButton(
                glyph = EsperGlyph.FORWARD,
                label = "Forward $seekSeconds seconds",
                onClick = onForward,
                seconds = seekSeconds,
                size = if (compact) 52.dp else 58.dp,
            )
            if (nextEpisode != null) {
                CenterTransportButton(
                    glyph = EsperGlyph.NEXT,
                    label = "Next episode",
                    onClick = onNext,
                    size = if (compact) 44.dp else 48.dp,
                )
            }
        }

        if (ended && nextEpisode != null && !autoAdvanceCancelled) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
                color = EsperColors.Background.copy(alpha = 0.9f),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Up next", color = EsperColors.Cyan, style = MaterialTheme.typography.labelLarge)
                    Text(
                        nextEpisodeLabel ?: nextEpisode.displayName.substringBeforeLast('.'),
                        color = EsperColors.Text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (autoPlayNextEpisode) {
                        Text(
                            "Starting in ${nextCountdown.coerceAtLeast(0)}s",
                            color = EsperColors.Muted,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onNext) {
                            Text(if (autoPlayNextEpisode) "Play now" else "Play next")
                        }
                        TextButton(onClick = onCancelAutoAdvance) {
                            Text(if (autoPlayNextEpisode) "Cancel" else "Stay here")
                        }
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(
                start = 20.dp,
                end = 20.dp,
                bottom = if (compact) 12.dp else 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (!ended && nextEpisode != null && remaining in 1..15_000) {
                TextButton(
                    onClick = onNext,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Next episode · ${nextEpisodeLabel ?: nextEpisode.displayName.substringBeforeLast('.')}")
                }
            }
            Slider(
                value = sliderPosition.coerceIn(0, duration.coerceAtLeast(0)).toFloat(),
                onValueChange = { onSeekTo(it.toLong()) },
                onValueChangeFinished = onSeekFinished,
                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                enabled = duration > 0,
                interactionSource = seekInteraction,
                colors = SliderDefaults.colors(
                    thumbColor = EsperColors.Cyan,
                    activeTrackColor = EsperColors.Cyan,
                    inactiveTrackColor = EsperColors.Text.copy(alpha = 0.3f),
                ),
                modifier = Modifier.semantics {
                    contentDescription =
                        "Playback position, ${formatTime(statePosition)} of ${formatTime(duration)}"
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(sliderPosition), style = MaterialTheme.typography.labelSmall, color = EsperColors.Text)
                TextButton(onClick = onToggleRemainingTime) {
                    Text(
                        if (showRemainingTime) "−${formatTime(remaining)}" else formatTime(duration),
                        style = MaterialTheme.typography.labelSmall,
                        color = EsperColors.Muted,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerShortcut("SPEED", "${speed}×", onSpeed)
                PlayerShortcut("AUDIO", "Track", onAudio)
                PlayerShortcut("SUBTITLES", "CC", onSubtitles)
                if (isTvEpisode || playbackQueue.size > 1) {
                    PlayerShortcut(
                        if (isTvEpisode) "EPISODES" else "QUEUE",
                        "List",
                        onOpenQueue,
                    )
                }
            }
        }
    }
}

@Composable
private fun CenterTransportButton(
    glyph: EsperGlyph,
    label: String,
    onClick: () -> Unit,
    seconds: Int? = null,
    size: androidx.compose.ui.unit.Dp = 58.dp,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(size).clip(CircleShape).background(EsperColors.Background.copy(alpha = 0.42f)),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            EsperIcon(glyph, label, Modifier.size(size * 0.47f), EsperColors.Text)
            if (seconds != null) {
                Text(seconds.toString(), style = MaterialTheme.typography.labelSmall, color = EsperColors.Text)
            }
        }
    }
}

@Composable
private fun PlayerShortcut(label: String, value: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = EsperColors.Muted)
            Text(value, style = MaterialTheme.typography.labelMedium, color = EsperColors.Text)
        }
    }
}

@Composable
private fun TrackChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    details: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(
            if (selected) EsperColors.Cyan.copy(alpha = 0.08f) else Color.Transparent,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, color = EsperColors.Text)
            details?.let {
                Text(it, color = EsperColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerSettingsPanel(
    settings: PlayerSettings,
    subtitleDelaySupported: Boolean,
    onUpdate: ((PlayerSettings) -> PlayerSettings) -> Unit,
    onSubtitleDelay: (Int) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsSection("Playback")
        SettingsChoiceRow(
            "Default speed",
            playbackSpeeds.map { it to "${it}×" },
            settings.defaultSpeed,
        ) { speed -> onUpdate { it.copy(defaultSpeed = speed) } }
        SettingsChoiceRow(
            "Double-tap seek",
            listOf(5, 10, 15, 30).map { it to "${it}s" },
            settings.doubleTapSeekSeconds,
        ) { seconds -> onUpdate { it.copy(doubleTapSeekSeconds = seconds) } }
        SettingsChoiceRow(
            "Auto-hide controls",
            listOf(2, 3, 5, 10).map { it to "${it}s" },
            settings.autoHideSeconds,
        ) { seconds -> onUpdate { it.copy(autoHideSeconds = seconds) } }
        SettingsChoiceRow(
            "Default screen fit",
            ScreenFitMode.entries.map { it.key to it.label },
            settings.defaultFitMode,
        ) { key -> onUpdate { it.copy(defaultFitMode = key) } }
        SettingsChoiceRow(
            "Orientation",
            listOf("system" to "Auto", "portrait" to "Portrait", "landscape" to "Landscape"),
            settings.orientationMode,
        ) { orientation -> onUpdate { it.copy(orientationMode = orientation) } }
        SettingsToggleRow("Brightness gestures", settings.brightnessGesturesEnabled) { enabled ->
            onUpdate { it.copy(brightnessGesturesEnabled = enabled) }
        }
        SettingsToggleRow("Volume gestures", settings.volumeGesturesEnabled) { enabled ->
            onUpdate { it.copy(volumeGesturesEnabled = enabled) }
        }

        SettingsSection("Subtitles")
        SettingsChoiceRow(
            "Text size",
            SubtitleSize.entries.map { it.textSizeSp to it.label },
            settings.subtitleFontSizeSp,
        ) { size -> onUpdate { it.copy(subtitleFontSizeSp = size) } }
        SettingsChoiceRow(
            "Text color",
            listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan"),
            settings.subtitleTextColor,
        ) { color -> onUpdate { it.copy(subtitleTextColor = color) } }
        Text(
            "Background opacity · ${(settings.subtitleBackgroundOpacity * 100).roundToInt()}%",
            color = EsperColors.Muted,
        )
        Slider(
            value = settings.subtitleBackgroundOpacity,
            onValueChange = { value -> onUpdate { it.copy(subtitleBackgroundOpacity = value) } },
            valueRange = 0f..0.9f,
            colors = playerSliderColors(),
        )
        SettingsToggleRow("Text shadow", settings.subtitleShadowEnabled) { enabled ->
            onUpdate { it.copy(subtitleShadowEnabled = enabled) }
        }
        Text(
            "Vertical position · ${(settings.subtitleVerticalPosition * 100).roundToInt()}%",
            color = EsperColors.Muted,
        )
        Slider(
            value = settings.subtitleVerticalPosition,
            onValueChange = { value -> onUpdate { it.copy(subtitleVerticalPosition = value) } },
            valueRange = 0.05f..0.45f,
            colors = playerSliderColors(),
        )
        if (subtitleDelaySupported) {
            Text("Subtitle delay · ${settings.subtitleDelayMs} ms", color = EsperColors.Muted)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = { onSubtitleDelay(settings.subtitleDelayMs - 250) }) {
                    Text("−250 ms")
                }
                TextButton(onClick = { onSubtitleDelay(0) }) { Text("Reset") }
                TextButton(onClick = { onSubtitleDelay(settings.subtitleDelayMs + 250) }) {
                    Text("+250 ms")
                }
            }
        } else {
            Text(
                "Timing adjustment is available for selected external SRT and WebVTT subtitles. " +
                    "Embedded subtitle tracks do not expose an offset.",
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        SettingsSection("Episodes")
        SettingsToggleRow("Automatically play next episode", settings.autoPlayNextEpisode) { enabled ->
            onUpdate { it.copy(autoPlayNextEpisode = enabled) }
        }
        SettingsChoiceRow(
            "Next episode countdown",
            listOf(3, 5, 8, 10, 15, 20).map { it to "${it}s" },
            settings.nextEpisodeCountdownSeconds,
        ) { seconds -> onUpdate { it.copy(nextEpisodeCountdownSeconds = seconds) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SettingsChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), color = EsperColors.Text)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        title.uppercase(),
        color = EsperColors.Cyan,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackQueueContent(
    queue: List<PlaybackQueueItem>,
    isTvEpisode: Boolean,
    currentMediaFileId: Long?,
    onSelect: (PlaybackQueueItem) -> Unit,
) {
    val seasons = remember(queue) { queue.mapNotNull { it.seasonNumber }.distinct().sorted() }
    var selectedSeason by remember(queue) { mutableStateOf<Int?>(null) }
    val visibleItems = remember(queue, selectedSeason) {
        if (selectedSeason == null) queue else queue.filter { it.seasonNumber == selectedSeason }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            if (isTvEpisode) "Episodes" else "Playback queue",
            style = MaterialTheme.typography.titleLarge,
            color = EsperColors.Text,
        )
        if (isTvEpisode && seasons.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = selectedSeason == null,
                    onClick = { selectedSeason = null },
                    label = { Text("All seasons") },
                )
                seasons.forEach { season ->
                    FilterChip(
                        selected = selectedSeason == season,
                        onClick = { selectedSeason = season },
                        label = { Text("Season $season") },
                    )
                }
            }
        }
        if (visibleItems.isEmpty()) {
            Text("No playable items are available.", color = EsperColors.Muted)
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 540.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(visibleItems, key = { it.mediaFile.id }) { item ->
                    PlaybackQueueRow(
                        item = item,
                        selected = item.mediaFile.id == currentMediaFileId,
                        onClick = { onSelect(item) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlaybackQueueRow(
    item: PlaybackQueueItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val artwork: ArtworkRequest = when {
        item.episode != null -> ArtworkRequests.episode(item.episode, item.show?.title ?: item.title)
        item.movie != null -> ArtworkRequests.moviePoster(item.movie)
        else -> ArtworkRequests.local(item.title)
    }
    val statusText = when {
        item.status?.isWatched == true -> "Watched"
        (item.status?.positionMs ?: 0L) > 0L ->
            "In progress · ${formatTime(item.status?.positionMs ?: 0L)}"
        else -> "Not started"
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) EsperColors.Cyan.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                request = artwork,
                contentDescription = "${item.title} artwork",
                modifier = Modifier.size(width = 72.dp, height = 52.dp),
            )
            Column(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    item.title,
                    color = if (selected) EsperColors.Cyan else EsperColors.Text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.subtitle?.let {
                    Text(it, color = EsperColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Text(statusText, color = EsperColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (selected) {
                EsperIcon(EsperGlyph.PLAY, "Now playing", Modifier.size(20.dp), EsperColors.Cyan)
            } else if (item.status?.isWatched == true) {
                EsperIcon(EsperGlyph.CHECK, "Watched", Modifier.size(20.dp), EsperColors.Cyan)
            }
        }
        val progress = item.status?.takeIf { !it.isWatched && it.durationMs > 0 }
            ?.let { (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) }
        progress?.let {
            LinearProgressIndicator(
                progress = { it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                color = EsperColors.Cyan,
                trackColor = EsperColors.SurfaceHigh,
            )
        }
    }
}

@Composable
private fun playerSliderColors() = SliderDefaults.colors(
    thumbColor = EsperColors.Cyan,
    activeTrackColor = EsperColors.Cyan,
    inactiveTrackColor = EsperColors.Text.copy(alpha = 0.25f),
)

private fun subtitleColor(color: String): Color =
    when (color) {
        "yellow" -> Color(0xFFFFE08A)
        "cyan" -> EsperColors.Cyan
        else -> Color.White
    }

private fun episodeLine(info: com.thepsychof.esper.data.EpisodePlaybackInfo): String {
    val season = info.seasonNumber?.let { "S${it.toString().padStart(2, '0')}" }
    val episode = "E${info.episodeNumber.toString().padStart(2, '0')}"
    return listOfNotNull(season, episode, info.episodeTitle).joinToString(" · ")
}

private suspend fun captureVideoFrame(surface: SurfaceView, width: Int, height: Int): Bitmap =
    suspendCancellableCoroutine { continuation ->
        if (width <= 0 || height <= 0 || !surface.holder.surface.isValid) {
            continuation.resumeWithException(IOException("The video frame is not ready to capture."))
            return@suspendCancellableCoroutine
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        continuation.invokeOnCancellation {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        PixelCopy.request(
            surface,
            bitmap,
            { result ->
                if (!continuation.isActive) {
                    if (!bitmap.isRecycled) bitmap.recycle()
                } else if (result == PixelCopy.SUCCESS) {
                    continuation.resume(bitmap)
                } else {
                    bitmap.recycle()
                    continuation.resumeWithException(
                        IOException("Could not capture the video frame (PixelCopy error $result)."),
                    )
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

private suspend fun saveScreenshot(context: Context, bitmap: Bitmap) =
    withContext(kotlinx.coroutines.Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = "Esper_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Esper")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                val directory = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Esper",
                )
                if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
                    throw IOException("Could not create the Pictures/Esper folder.")
                }
                put(MediaStore.Images.Media.DATA, File(directory, displayName).absolutePath)
            }
        }
        val imageUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create a screenshot in Pictures/Esper.")
        try {
            val output = resolver.openOutputStream(imageUri)
                ?: throw IOException("Could not open the screenshot for writing.")
            output.use {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                    throw IOException("Could not encode the video screenshot.")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                if (resolver.update(imageUri, published, null, null) != 1) {
                    throw IOException("Could not finish saving the screenshot.")
                }
            }
        } catch (error: Exception) {
            resolver.delete(imageUri, null, null)
            throw error
        }
    }

private fun getDisplayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        ?.takeIf(String::isNotBlank)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "External subtitles"

private fun getSubtitleMimeType(context: Context, uri: Uri): String? {
    val extension = getDisplayName(context, uri).substringAfterLast('.', "").lowercase()
    return when (extension) {
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "vtt" -> MimeTypes.TEXT_VTT
        "ssa", "ass" -> MimeTypes.TEXT_SSA
        "ttml", "xml" -> MimeTypes.APPLICATION_TTML
        else -> context.contentResolver.getType(uri)?.takeIf {
            it in setOf(MimeTypes.APPLICATION_SUBRIP, MimeTypes.TEXT_VTT, MimeTypes.TEXT_SSA, MimeTypes.APPLICATION_TTML)
        }
    }
}

private fun formatTime(timeMs: Long): String {
    val totalSeconds = timeMs.coerceAtLeast(0) / 1_000
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3_600
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(totalSeconds / 60, seconds)
    }
}
