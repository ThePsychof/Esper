package com.thepsychof.esper.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.database.ContentObserver
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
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
import com.thepsychof.esper.R
import com.thepsychof.esper.data.MediaFile
import com.thepsychof.esper.data.PlaybackQueueItem
import com.thepsychof.esper.data.PlayerSettings
import com.thepsychof.esper.data.PlaybackStatus
import com.thepsychof.esper.data.WatchState
import com.thepsychof.esper.data.NetworkWatchSelection
import com.thepsychof.esper.party.PartySession
import com.thepsychof.esper.data.TmdbCandidate
import com.thepsychof.esper.ui.NetworkWatchHint
import com.thepsychof.esper.data.episodeIdentifier
import com.thepsychof.esper.data.seasonEpisodeIdentifier
import com.thepsychof.esper.ui.components.ArtworkImage
import com.thepsychof.esper.ui.components.ArtworkRequest
import com.thepsychof.esper.ui.components.ArtworkRequests
import com.thepsychof.esper.ui.PlayerViewModel
import com.thepsychof.esper.ui.TvPresentation
import com.thepsychof.esper.ui.CastService
import com.thepsychof.esper.ui.ScreenMirror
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
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding

internal val playbackSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

private enum class TrackDialog { AUDIO, SUBTITLES }
private enum class PlayerGesture { SEEK, BRIGHTNESS, VOLUME }
private enum class PlaybackLockIndicator { LOCK, UNLOCK }
internal enum class ScreenFitMode(val label: String, val zoom: Float = 1f) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom", 1.18f);

    val key: String get() = name.lowercase()

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: FIT
    }
}

internal data class PlayerVideoSurfaceTransform(
    val scale: Float,
    val translationXPx: Float,
    val translationYPx: Float,
)

internal data class PlayerVideoFrameBounds(
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
) {
    val widthPx: Float get() = rightPx - leftPx
    val heightPx: Float get() = bottomPx - topPx
}

internal fun playerVideoSurfaceTransform(
    zoom: Float,
    horizontalPosition: Float,
    verticalPosition: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    surfaceWidthPx: Float,
    surfaceHeightPx: Float,
): PlayerVideoSurfaceTransform {
    val scale = zoom.takeIf(Float::isFinite)?.coerceIn(0.5f, 3f) ?: 1f

    fun translation(position: Float, viewportSize: Float, surfaceSize: Float): Float {
        if (!viewportSize.isFinite() || viewportSize <= 0f ||
            !surfaceSize.isFinite() || surfaceSize <= 0f
        ) return 0f
        val scaledSize = surfaceSize * scale
        val overflow = ((scaledSize - viewportSize) / 2f).coerceAtLeast(0f)
        val minimumVisibleAllowance = minOf(viewportSize * 0.1f, scaledSize * 0.4f)
        val maxTranslation = minOf(overflow + minimumVisibleAllowance, scaledSize * 0.4f)
        return (position.takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: 0f) * maxTranslation
    }

    return PlayerVideoSurfaceTransform(
        scale = scale,
        translationXPx = translation(horizontalPosition, viewportWidthPx, surfaceWidthPx),
        translationYPx = translation(verticalPosition, viewportHeightPx, surfaceHeightPx),
    )
}

internal fun playerVideoFrameBounds(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    surfaceWidthPx: Float,
    surfaceHeightPx: Float,
    transform: PlayerVideoSurfaceTransform,
): PlayerVideoFrameBounds? {
    if (!viewportWidthPx.isFinite() || viewportWidthPx <= 0f ||
        !viewportHeightPx.isFinite() || viewportHeightPx <= 0f ||
        !surfaceWidthPx.isFinite() || surfaceWidthPx <= 0f ||
        !surfaceHeightPx.isFinite() || surfaceHeightPx <= 0f ||
        !transform.scale.isFinite() || transform.scale <= 0f ||
        !transform.translationXPx.isFinite() ||
        !transform.translationYPx.isFinite()
    ) return null

    val frameCenterX = viewportWidthPx / 2f + transform.translationXPx
    val frameCenterY = viewportHeightPx / 2f + transform.translationYPx
    val halfFrameWidth = surfaceWidthPx * transform.scale / 2f
    val halfFrameHeight = surfaceHeightPx * transform.scale / 2f
    val frameLeft = frameCenterX - halfFrameWidth
    val frameTop = frameCenterY - halfFrameHeight
    val frameRight = frameCenterX + halfFrameWidth
    val frameBottom = frameCenterY + halfFrameHeight
    if (!frameLeft.isFinite() || !frameTop.isFinite() ||
        !frameRight.isFinite() || !frameBottom.isFinite()
    ) return null

    return PlayerVideoFrameBounds(frameLeft, frameTop, frameRight, frameBottom)
}

internal fun playerVisibleVideoFrameBounds(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    surfaceWidthPx: Float,
    surfaceHeightPx: Float,
    transform: PlayerVideoSurfaceTransform,
): PlayerVideoFrameBounds? {
    val frame = playerVideoFrameBounds(
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        surfaceWidthPx = surfaceWidthPx,
        surfaceHeightPx = surfaceHeightPx,
        transform = transform,
    ) ?: return null

    val left = maxOf(0f, frame.leftPx)
    val top = maxOf(0f, frame.topPx)
    val right = minOf(viewportWidthPx, frame.rightPx)
    val bottom = minOf(viewportHeightPx, frame.bottomPx)
    return if (right > left && bottom > top) {
        PlayerVideoFrameBounds(left, top, right, bottom)
    } else {
        null
    }
}

private val originalDisplayCutoutModes = WeakHashMap<Window, Int>()

private fun setPlayerSystemBars(window: Window, hidden: Boolean) {
    if (hidden) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            originalDisplayCutoutModes.putIfAbsent(
                window,
                attributes.layoutInDisplayCutoutMode,
            )
            attributes.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = attributes
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        originalDisplayCutoutModes.remove(window)?.let { originalMode ->
            val attributes = window.attributes
            attributes.layoutInDisplayCutoutMode = originalMode
            window.attributes = attributes
        }
    }

    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior = if (hidden) {
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    } else {
        WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    }
    if (hidden) {
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

internal fun playerSubtitleControlClearancePx(
    frameBottomPx: Float,
    viewportHeightPx: Float,
    controlBarHeightPx: Float,
    gapPx: Float,
): Float {
    if (!frameBottomPx.isFinite() || !viewportHeightPx.isFinite() ||
        !controlBarHeightPx.isFinite() || !gapPx.isFinite()
    ) return 0f
    return maxOf(
        0f,
        frameBottomPx - viewportHeightPx + controlBarHeightPx.coerceAtLeast(0f) +
            gapPx.coerceAtLeast(0f),
    )
}

@Suppress("DEPRECATION")
private fun currentDisplayRotation(activity: Activity?): Int {
    if (activity == null) return android.view.Surface.ROTATION_90
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display?.rotation ?: android.view.Surface.ROTATION_90
    } else {
        activity.windowManager.defaultDisplay.rotation
    }
}

private fun currentPlaybackBrightness(activity: Activity?): Float {
    val windowBrightness = activity?.window?.attributes?.screenBrightness
    if (windowBrightness != null && windowBrightness in 0f..1f) return windowBrightness

    val systemBrightness = activity?.let {
        Settings.System.getInt(it.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
    }
    return systemBrightness?.takeIf { it >= 0 }?.div(255f)?.coerceIn(0f, 1f) ?: 0.5f
}

@Composable
internal fun ApplyPlayerDialogSystemBars(fullscreen: Boolean, activity: Activity?) {
    val view = LocalView.current
    DisposableEffect(view, fullscreen, activity) {
        val dialogWindow = (view.parent as? DialogWindowProvider)?.window
        if (fullscreen && dialogWindow != null) {
            setPlayerSystemBars(dialogWindow, hidden = true)
        }
        onDispose {
            if (fullscreen) {
                activity?.window?.let { setPlayerSystemBars(it, hidden = true) }
            }
        }
    }
}

private data class GestureFeedback(
    val label: String,
    val progress: Float? = null,
    val gesture: PlayerGesture? = null,
)

private class PlaybackSystemControlSession(
    private val window: Window?,
    private val audioManager: AudioManager,
) {
    private val originalBrightness =
        window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private val preferences =
        window?.context?.getSharedPreferences("player_brightness", Context.MODE_PRIVATE)
    private var restored = false

    init {
        applySavedBrightness()
    }

    private fun setBrightness(value: Float) {
        window?.let {
            val attributes = it.attributes
            attributes.screenBrightness = value
            it.attributes = attributes
        }
    }

    private fun applySavedBrightness() {
        val saved = preferences?.getFloat("level", -1f) ?: -1f
        if (saved >= 0f) setBrightness(saved)
    }

    @Synchronized
    fun restore() {
        if (restored) return
        restored = true
        val current = window?.attributes?.screenBrightness ?: -1f
        if (current >= 0f) preferences?.edit()?.putFloat("level", current)?.apply()
        setBrightness(originalBrightness)
    }

    @Synchronized
    fun resume() {
        restored = false
        applySavedBrightness()
    }
}

private object PlaybackSystemControlSessions {
    private var activeSession: PlaybackSystemControlSession? = null

    @Synchronized
    fun enter(window: Window?, audioManager: AudioManager): PlaybackSystemControlSession {
        activeSession?.restore()
        return PlaybackSystemControlSession(window, audioManager).also { activeSession = it }
    }

    @Synchronized
    fun restore(session: PlaybackSystemControlSession) {
        if (activeSession === session) session.restore()
    }

    @Synchronized
    fun resume(session: PlaybackSystemControlSession) {
        if (activeSession === session) session.resume()
    }

    @Synchronized
    fun leave(session: PlaybackSystemControlSession) {
        if (activeSession === session) {
            try {
                session.restore()
            } finally {
                activeSession = null
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
fun PlayerScreen(
    uri: String,
    title: String,
    mediaFileId: Long?,
    onFullscreenChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val voiceBoost by viewModel.voiceBoost.collectAsStateWithLifecycle()
    val latestState by rememberUpdatedState(state)
    val screenshotScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val activity = context as? Activity
    var activeUri by rememberSaveable { mutableStateOf(uri) }
    var activeTitle by rememberSaveable { mutableStateOf(title) }
    var activeMediaFileId by rememberSaveable { mutableStateOf(mediaFileId) }
    val initialOrientation = rememberSaveable {
        if (activity?.resources?.configuration?.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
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
    var lockedOrientation by rememberSaveable { mutableStateOf<Int?>(null) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var autoFullscreenDone by rememberSaveable(activeUri) { mutableStateOf(false) }
    var screenFitMode by rememberSaveable(activeUri, playerSettings.defaultFitMode) {
        mutableStateOf(ScreenFitMode.fromKey(playerSettings.defaultFitMode))
    }
    var videoZoom by rememberSaveable { mutableFloatStateOf(playerSettings.videoZoom) }
    var videoHorizontalPosition by rememberSaveable {
        mutableFloatStateOf(playerSettings.videoHorizontalPosition)
    }
    var videoVerticalPosition by rememberSaveable {
        mutableFloatStateOf(playerSettings.videoVerticalPosition)
    }
    LaunchedEffect(
        activeUri,
        playerSettings.videoZoom,
        playerSettings.videoHorizontalPosition,
        playerSettings.videoVerticalPosition,
    ) {
        videoZoom = playerSettings.videoZoom
        videoHorizontalPosition = playerSettings.videoHorizontalPosition
        videoVerticalPosition = playerSettings.videoVerticalPosition
    }
    var showMoreOptions by remember { mutableStateOf(false) }
    var showTracksMenu by remember { mutableStateOf(false) }
    var showTrackDialog by remember { mutableStateOf<TrackDialog?>(null) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showFitDialog by remember { mutableStateOf(false) }
    var showVideoAdjustmentDialog by remember { mutableStateOf(false) }
    var showSubtitleStyleDialog by remember { mutableStateOf(false) }
    var showPlayerSettingsDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showPartyDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showOnlineSubtitles by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    var tvOnlyMode by remember { mutableStateOf(false) }
    val tvOnlyModeLatest by rememberUpdatedState(tvOnlyMode)
    var tvConnected by remember { mutableStateOf(TvPresentation.findDisplay(context) != null) }
    var tvPresentation by remember { mutableStateOf<TvPresentation?>(null) }
    val partyState by PartySession.state.collectAsStateWithLifecycle()
    var externalSubtitleError by remember { mutableStateOf<String?>(null) }
    var interactionRevision by remember { mutableIntStateOf(0) }
    var lockIndicatorRevision by remember { mutableIntStateOf(0) }
    var temporaryLockIndicator by remember { mutableStateOf<PlaybackLockIndicator?>(null) }
    var displayedLockIndicator by remember { mutableStateOf<PlaybackLockIndicator?>(null) }
    var gestureInProgress by remember { mutableStateOf(false) }
    var suppressTapForGesture by remember { mutableStateOf(false) }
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
    val hadKeepScreenOn = remember(activity) {
        activity?.window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
    }

    fun markInteraction() {
        controlsVisible = true
        interactionRevision++
    }

    fun persistVideoAdjustment() {
        viewModel.updatePlayerSettings {
            it.copy(
                videoZoom = videoZoom,
                videoHorizontalPosition = videoHorizontalPosition,
                videoVerticalPosition = videoVerticalPosition,
            )
        }
    }

    fun resetVideoAdjustment() {
        videoZoom = 1f
        videoHorizontalPosition = 0f
        videoVerticalPosition = 0f
        persistVideoAdjustment()
    }

    fun showLockIndicator(indicator: PlaybackLockIndicator) {
        temporaryLockIndicator = indicator
        displayedLockIndicator = indicator
        lockIndicatorRevision++
    }

    fun clearLockIndicator() {
        temporaryLockIndicator = null
        lockIndicatorRevision++
    }

    fun playMedia(mediaFile: MediaFile) {
        viewModel.persistPosition {
            activeUri = mediaFile.contentUri
            activeTitle = mediaFile.displayName
            activeMediaFileId = mediaFile.id
        }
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

    var inPip by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        val host = activity as? androidx.activity.ComponentActivity
        val listener = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> {
            inPip = it.isInPictureInPictureMode
        }
        host?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { host?.removeOnPictureInPictureModeChangedListener(listener) }
    }
    val controlsDisplayed = !locked && controlsVisible && !inPip

    var seekTotal by remember { mutableLongStateOf(0L) }

    fun seekBy(deltaMs: Long) {
        val sign = if (deltaMs < 0) "−" else "+"
        val previous = gestureFeedback
        val stacking = previous?.gesture == PlayerGesture.SEEK &&
            previous.label.startsWith(sign) && '·' !in previous.label
        seekTotal = (if (stacking) seekTotal else 0L) + abs(deltaMs)
        val duration = latestState.durationMs
        val target = (latestState.positionMs + deltaMs).coerceAtLeast(0)
            .let { if (duration > 0) it.coerceAtMost(duration) else it }
        viewModel.seekTo(target)
        gestureFeedback = GestureFeedback(
            label = "$sign ${formatTime(seekTotal)}",
            progress = if (latestState.durationMs > 0) {
                target.toFloat() / latestState.durationMs
            } else {
                null
            },
            gesture = PlayerGesture.SEEK,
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

    LaunchedEffect(activeUri, activeMediaFileId) {
        autoAdvanceCancelled = false
        locked = false
        viewModel.open(activeUri, activeMediaFileId)
    }
    LaunchedEffect(fullscreen) {
        onFullscreenChanged(fullscreen)
        if (!fullscreen) lockedOrientation = null
    }
    LaunchedEffect(state.videoWidth, state.videoHeight) {
        if (!autoFullscreenDone && state.videoWidth > 0 && state.videoHeight > 0) {
            autoFullscreenDone = true
            if (playerSettings.orientationMode != "portrait" && state.videoWidth >= state.videoHeight) {
                fullscreen = true
            }
        }
    }
    LaunchedEffect(state.isPlaying, locked) {
        if (!viewModel.player.playWhenReady && !locked && !gestureInProgress) controlsVisible = true
    }
    LaunchedEffect(
        state.isPlaying,
        state.isEnded,
        controlsVisible,
        interactionRevision,
        sliderPosition,
        gestureInProgress,
        showMoreOptions,
        showTracksMenu,
        showTrackDialog,
        showSpeedDialog,
        showFitDialog,
        showVideoAdjustmentDialog,
        showSubtitleStyleDialog,
        showPlayerSettingsDialog,
        showQueueSheet,
        showInfoDialog,
        playerSettings.autoHideSeconds,
        locked,
    ) {
        if (controlsVisible && state.isPlaying && sliderPosition == null && !gestureInProgress &&
            !showMoreOptions && !showTracksMenu && showTrackDialog == null && !showSpeedDialog &&
            !showFitDialog && !showSubtitleStyleDialog && !showPlayerSettingsDialog &&
            !showVideoAdjustmentDialog && !showQueueSheet && !showInfoDialog && !state.isEnded && !locked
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
    LaunchedEffect(lockIndicatorRevision) {
        if (temporaryLockIndicator != null) {
            delay(850)
            temporaryLockIndicator = null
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
                if (!tvOnlyModeLatest) viewModel.player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.persistPosition()
        }
    }
    LaunchedEffect(
        fullscreen,
        lockedOrientation,
        autoFullscreenDone,
        state.videoWidth,
        state.videoHeight,
        playerSettings.orientationMode,
        showMoreOptions,
        showTracksMenu,
        showTrackDialog,
        showSpeedDialog,
        showFitDialog,
        showVideoAdjustmentDialog,
        showSubtitleStyleDialog,
        showPlayerSettingsDialog,
        showQueueSheet,
        showInfoDialog,
        activity,
    ) {
        val playerActivity = activity ?: return@LaunchedEffect
        val lockedNow = lockedOrientation
        playerActivity.requestedOrientation = when {
            lockedNow != null -> lockedNow
            playerSettings.orientationMode == "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            fullscreen || playerSettings.orientationMode == "landscape" ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            autoFullscreenDone && state.videoHeight > 0 && state.videoWidth >= state.videoHeight ->
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
        playerActivity.window?.let { setPlayerSystemBars(it, hidden = true) }
    }
    DisposableEffect(lifecycleOwner, activity, fullscreen) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                activity?.window?.let { setPlayerSystemBars(it, hidden = true) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(lifecycleOwner, activity, audioManager) {
        val session = PlaybackSystemControlSessions.enter(activity?.window, audioManager)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> PlaybackSystemControlSessions.restore(session)
                Lifecycle.Event.ON_START -> PlaybackSystemControlSessions.resume(session)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            PlaybackSystemControlSessions.leave(session)
        }
    }
    DisposableEffect(context, audioManager) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
                val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val progress = volume.toFloat() / maxMusicVolume
                gestureFeedback = GestureFeedback(
                    "Volume ${(progress * 100f).roundToInt()}%",
                    progress,
                    PlayerGesture.VOLUME,
                )
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor("volume_music"),
            false,
            observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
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
                setPlayerSystemBars(window, hidden = false)
            }
            if (activity?.isChangingConfigurations != true) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    DisposableEffect(context) {
        val manager = context.getSystemService(Context.DISPLAY_SERVICE)
            as android.hardware.display.DisplayManager
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                tvConnected = TvPresentation.findDisplay(context) != null
            }
            override fun onDisplayRemoved(displayId: Int) {
                tvConnected = TvPresentation.findDisplay(context) != null
            }
            override fun onDisplayChanged(displayId: Int) {}
        }
        manager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        tvConnected = TvPresentation.findDisplay(context) != null
        onDispose { manager.unregisterDisplayListener(listener) }
    }
    DisposableEffect(tvOnlyMode) {
        if (tvOnlyMode) CastService.start(context)
        onDispose { if (tvOnlyMode) CastService.stop(context) }
    }
    LaunchedEffect(tvPresentation, playerSettings) {
        tvPresentation?.applySettings(playerSettings)
    }
    DisposableEffect(tvOnlyMode) {
        if (!tvOnlyMode) return@DisposableEffect onDispose { }
        val shown = TvPresentation.create(context)
        if (shown == null) {
            tvOnlyMode = false
            gestureFeedback = GestureFeedback("No TV connected. Use Screen mirroring first")
            return@DisposableEffect onDispose { }
        }
        shown.setOnDismissListener { tvOnlyMode = false }
        tvPresentation = shown
        viewModel.player.setVideoSurfaceView(shown.surfaceView)
        onDispose {
            tvPresentation = null
            shown.setOnDismissListener(null)
            shown.dismiss()
        }
    }
    LaunchedEffect(tvPresentation, state.videoWidth, state.videoHeight, state.videoPixelRatio) {
        if (state.videoWidth > 0 && state.videoHeight > 0) {
            tvPresentation?.setAspect(
                state.videoWidth.toFloat() * state.videoPixelRatio / state.videoHeight,
            )
        }
    }
    LaunchedEffect(tvPresentation, state.isExternalSubtitleActive) {
        val tv = tvPresentation ?: return@LaunchedEffect
        if (state.isExternalSubtitleActive) {
            tv.setCues(emptyList())
            viewModel.externalSubtitleText.collect { tv.setExternalText(it) }
        } else {
            tv.setExternalText(null)
            viewModel.cues.collect { tv.setCues(it) }
        }
    }

    BackHandler {
        when {
            showMoreOptions || showTracksMenu -> {
                showMoreOptions = false
                showTracksMenu = false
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
            }
            surfaceWidth *= screenFitMode.zoom
            surfaceHeight *= screenFitMode.zoom
        }
        val density = LocalDensity.current
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val surfaceWidthPx = with(density) { surfaceWidth.toPx() }
        val surfaceHeightPx = with(density) { surfaceHeight.toPx() }
        val videoTransform = playerVideoSurfaceTransform(
            zoom = videoZoom,
            horizontalPosition = videoHorizontalPosition,
            verticalPosition = videoVerticalPosition,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            surfaceWidthPx = surfaceWidthPx,
            surfaceHeightPx = surfaceHeightPx,
        )
        val videoFrameBounds = playerVideoFrameBounds(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            surfaceWidthPx = surfaceWidthPx,
            surfaceHeightPx = surfaceHeightPx,
            transform = videoTransform,
        )
        if (activeUri.isBlank()) {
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
            update = { if (!tvOnlyMode) viewModel.player.setVideoSurfaceView(it) },
            onRelease = {
                viewModel.player.clearVideoSurfaceView(it)
                if (videoSurfaceView === it) videoSurfaceView = null
            },
            modifier = Modifier
                .absoluteOffset {
                    IntOffset(
                        videoTransform.translationXPx.roundToInt(),
                        videoTransform.translationYPx.roundToInt(),
                    )
                }
                .requiredSize(
                    width = surfaceWidth * videoTransform.scale,
                    height = surfaceHeight * videoTransform.scale,
                ),
        )

        if (tvOnlyMode) {
            Text(
                "Playing on TV",
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (!state.isExternalSubtitleActive) {
            EmbeddedSubtitles(
                viewModel.cues, playerSettings, videoFrameBounds,
                viewportWidthPx, viewportHeightPx, controlsDisplayed, inPip,
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(
                    viewModel,
                    locked,
                    activeUri,
                    playerSettings,
                    playerSettings.brightnessGesturesEnabled,
                    playerSettings.volumeGesturesEnabled,
                    playerSettings.doubleTapSeekSeconds,
                ) {
                    awaitEachGesture {
                        // Track control-area downs too, but let controls that consume movement own their drag.
                        val down = awaitFirstDown(requireUnconsumed = false)
                        suppressTapForGesture = false
                        if (locked) return@awaitEachGesture
                        val start = down.position
                        dragStartPosition = latestState.positionMs
                        seekTarget = dragStartPosition
                        dragStartVolume =
                            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                maxMusicVolume
                        dragStartBrightness = currentPlaybackBrightness(activity)
                        dragDistanceY = 0f
                        var dragging = false
                        var anyPressed: Boolean
                        var pinched = false
                        var resumeAfterSeek = false
                        val edge = 48.dp.toPx()
                        gestureMode = null

                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            anyPressed = pressed.isNotEmpty()
                            if (pressed.size > 1 && !dragging) {
                                pinched = true
                                suppressTapForGesture = true
                                videoZoom = (videoZoom * event.calculateZoom()).coerceIn(0.5f, 3f)
                                gestureFeedback = GestureFeedback("Zoom ${(videoZoom * 100).roundToInt()}%")
                                event.changes.forEach { it.consume() }
                            } else if (pressed.size == 1 && !pinched) {
                                val change = pressed.first()
                                val childOwnsGesture = down.isConsumed && change.isConsumed
                                val total = change.position - start
                                if (!childOwnsGesture && !dragging &&
                                    start.y > edge && start.y < size.height - edge &&
                                    total.getDistance() > viewConfiguration.touchSlop
                                ) {
                                    val horizontal = abs(total.x)
                                    val vertical = abs(total.y)
                                    val horizontalSwipe = horizontal >= vertical * 1.15f
                                    val verticalSwipe = vertical >= horizontal * 1.15f
                                    val leftGestureZone = start.x < size.width * 3f / 7f
                                    val rightGestureZone = start.x > size.width * 4f / 7f
                                    val verticalGesture = verticalSwipe && !locked &&
                                        (playerSettings.brightnessGesturesEnabled ||
                                            playerSettings.volumeGesturesEnabled)
                                    if (horizontalSwipe || verticalGesture) {
                                        dragging = true
                                        suppressTapForGesture = true
                                        gestureMode = when {
                                            !locked && horizontalSwipe &&
                                                latestState.durationMs > 0 &&
                                                viewModel.player.isCurrentMediaItemSeekable ->
                                                PlayerGesture.SEEK
                                            verticalGesture -> when {
                                                leftGestureZone &&
                                                    playerSettings.brightnessGesturesEnabled ->
                                                    PlayerGesture.BRIGHTNESS
                                                rightGestureZone &&
                                                    playerSettings.volumeGesturesEnabled ->
                                                    PlayerGesture.VOLUME
                                                playerSettings.brightnessGesturesEnabled &&
                                                    !playerSettings.volumeGesturesEnabled ->
                                                    PlayerGesture.BRIGHTNESS
                                                playerSettings.volumeGesturesEnabled &&
                                                    !playerSettings.brightnessGesturesEnabled ->
                                                    PlayerGesture.VOLUME
                                                else -> null
                                            }
                                            else -> null
                                        }
                                        if (!locked) {
                                            gestureInProgress = true
                                        }
                                    }
                                }
                                if (dragging) {
                                    val amount = change.positionChange()
                                    when (gestureMode) {
                                        PlayerGesture.SEEK -> {
                                            if (viewModel.player.playWhenReady) {
                                                resumeAfterSeek = true
                                                viewModel.player.pause()
                                            }
                                            // full-width swipe = 90 seconds
                                            val seekDistance = (abs(total.x) / size.width * 90_000f).toLong()
                                            seekTarget = (dragStartPosition +
                                                if (total.x < 0) -seekDistance else seekDistance)
                                                .coerceIn(0, latestState.durationMs)
                                            viewModel.previewSeek(seekTarget)
                                            val difference = seekTarget - dragStartPosition
                                            gestureFeedback = GestureFeedback(
                                                "${if (difference < 0) "−" else "+"} " +
                                                    "${formatTime(abs(difference))} · ${formatTime(seekTarget)}",
                                                progress = seekTarget.toFloat() /
                                                    latestState.durationMs.coerceAtLeast(1),
                                                gesture = PlayerGesture.SEEK,
                                            )
                                        }
                                        PlayerGesture.BRIGHTNESS -> {
                                            dragDistanceY += amount.y
                                            val value = (
                                                dragStartBrightness - dragDistanceY / size.height * 1.25f
                                                )
                                                .coerceIn(0f, 1f)
                                            activity?.window?.let { window ->
                                                val attributes = window.attributes
                                                attributes.screenBrightness = value
                                                window.attributes = attributes
                                            }
                                            gestureFeedback = GestureFeedback(
                                                "Brightness ${(value * 100).roundToInt()}%",
                                                value,
                                                PlayerGesture.BRIGHTNESS,
                                            )
                                        }
                                        PlayerGesture.VOLUME -> {
                                            dragDistanceY += amount.y
                                            val value = (
                                                dragStartVolume - dragDistanceY / size.height * 1.25f
                                                )
                                                .coerceIn(0f, 1f)
                                            audioManager.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                (value * maxMusicVolume).roundToInt(),
                                                0,
                                            )
                                            val actualVolume =
                                                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            val actualProgress =
                                                actualVolume.toFloat() / maxMusicVolume
                                            gestureFeedback = GestureFeedback(
                                                "Volume ${(actualProgress * 100).roundToInt()}%",
                                                actualProgress,
                                                PlayerGesture.VOLUME,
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
                        if (resumeAfterSeek) viewModel.player.play()
                        if (pinched) persistVideoAdjustment()
                        if (dragging) {
                            gestureInProgress = false
                            gestureMode = null
                        }
                    }
                }
                .pointerInput(
                    viewModel,
                    locked,
                    showMoreOptions,
                    showTracksMenu,
                    playerSettings.doubleTapSeekSeconds,
                ) {
                    var speedBeforeBoost: Float? = null
                    detectTapGestures(
                        onLongPress = {
                            if (!locked && latestState.isPlaying) {
                                speedBeforeBoost = latestState.playbackSpeed
                                viewModel.setPlaybackSpeed(2f)
                                controlsVisible = false
                                gestureInProgress = true
                                gestureFeedback = GestureFeedback("2× speed")
                            }
                        },
                        onPress = {
                            tryAwaitRelease()
                            speedBeforeBoost?.let {
                                viewModel.setPlaybackSpeed(it)
                                speedBeforeBoost = null
                                gestureInProgress = false
                                gestureFeedback = null
                            }
                        },
                        onDoubleTap = { offset ->
                            if (locked) {
                                showLockIndicator(PlaybackLockIndicator.UNLOCK)
                                return@detectTapGestures
                            }
                            when {
                                offset.x < size.width / 4f ->
                                    seekBy(-playerSettings.doubleTapSeekSeconds * 1_000L)
                                offset.x > size.width * 3f / 4f ->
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
                            when {
                                suppressTapForGesture -> {
                                    suppressTapForGesture = false
                                }
                                locked -> showLockIndicator(PlaybackLockIndicator.UNLOCK)
                                showMoreOptions || showTracksMenu -> {
                                    showMoreOptions = false
                                    showTracksMenu = false
                                }
                                else -> {
                                    controlsVisible = !controlsVisible
                                    interactionRevision++
                                }
                            }
                        },
                    )
                },
        )

        AnimatedVisibility(
            visible = controlsDisplayed,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                ),
        ) {
            if (!locked) {
                PlayerControlsOverlay(
                hasLibraryItem = activeMediaFileId != null,
                title = state.episodeInfo?.showTitle ?: state.mediaTitle ?: activeTitle,
                episodeLine = state.episodeInfo?.let(::episodeLine),
                isTvEpisode = state.episodeInfo != null,
                statePosition = state.positionMs,
                duration = state.durationMs,
                currentMediaFileId = state.mediaFile?.id ?: activeMediaFileId,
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
                tracksExpanded = showTracksMenu,
                subtitleFontSizeSp = playerSettings.subtitleFontSizeSp,
                showRemainingTime = showRemainingTime,
                episodeCount = state.episodeInfo?.let { 1 + it.additionalEpisodeNumbers.size } ?: 1,
                sliderPosition = sliderPosition ?: state.positionMs,
                fitMode = screenFitMode,
                onBack = {
                    markInteraction()
                    viewModel.persistPosition(onBack)
                },
                onMoreClick = {
                    markInteraction()
                    showTracksMenu = false
                    showMoreOptions = !showMoreOptions
                },
                onMoreDismiss = { showMoreOptions = false },
                onTracksMenuClick = {
                    markInteraction()
                    showMoreOptions = false
                    showTracksMenu = !showTracksMenu
                },
                onTracksMenuDismiss = { showTracksMenu = false },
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
                onPrevious = { mediaFile -> mediaFile?.let(::playMedia) },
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
                onNext = { mediaFile -> mediaFile?.let(::playMedia) },
                onToggleFullscreen = {
                    fullscreen = !fullscreen
                    markInteraction()
                },
                onOpenSpeed = { showSpeedDialog = true },
                onOpenTracks = {
                    showMoreOptions = false
                    showTracksMenu = false
                    showTrackDialog = it
                },
                onOpenFit = {
                    val next = ScreenFitMode.entries[(screenFitMode.ordinal + 1) % ScreenFitMode.entries.size]
                    screenFitMode = next
                    viewModel.updatePlayerSettings { it.copy(defaultFitMode = next.key) }
                    gestureFeedback = GestureFeedback(next.label)
                    markInteraction()
                },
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
                    showTracksMenu = false
                    gestureFeedback = null
                    showLockIndicator(PlaybackLockIndicator.LOCK)
                },
                onOpenVideoAdjustment = {
                    showMoreOptions = false
                    showTracksMenu = false
                    showVideoAdjustmentDialog = true
                    markInteraction()
                },
                onToggleRemainingTime = { showRemainingTime = !showRemainingTime },
                onMoreInteraction = ::markInteraction,
                rotationLocked = lockedOrientation != null,
                onRotateLock = {
                    if (lockedOrientation != null) {
                        lockedOrientation = null
                        gestureFeedback = GestureFeedback("Rotation unlocked")
                    } else {
                        lockedOrientation =
                            if (currentDisplayRotation(activity) == android.view.Surface.ROTATION_270) {
                                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            }
                        fullscreen = true
                        gestureFeedback = GestureFeedback("Landscape locked")
                    }
                    markInteraction()
                },
                loopLabel = loopLabel(state.loopStartMs, state.loopEndMs),
                sleepRemainingMs = state.sleepRemainingMs,
                onCycleLoop = viewModel::cycleLoop,
                onOpenSleep = { showSleepDialog = true },
                partyActive = partyState.role != PartySession.Role.NONE,
                onOpenParty = { showPartyDialog = true },
                castActive = tvOnlyMode,
                castConnected = tvConnected,
                onOpenCast = {
                    markInteraction()
                    if (!tvConnected) {
                        ScreenMirror.open(context)
                    } else if (tvOnlyMode) {
                        tvOnlyMode = false
                        gestureFeedback = GestureFeedback("Both screens")
                    } else {
                        tvOnlyMode = true
                        gestureFeedback = GestureFeedback("TV only")
                    }
                },
                onCastLongPress = {
                    tvOnlyMode = false
                    ScreenMirror.open(context, disconnect = true)
                },
                voiceBoost = voiceBoost,
                onToggleVoiceBoost = {
                    viewModel.setVoiceBoost(!voiceBoost)
                    gestureFeedback = GestureFeedback(
                        if (voiceBoost) "Voice boost off" else "Voice boost on",
                    )
                    markInteraction()
                },
                onScreenshot = {
                    markInteraction()
                    requestScreenshot()
                },
                )
            }
        }

        if ((!state.isReady && state.durationMs <= 0) || state.error != null) {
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
                        TextButton(enabled = !locked, onClick = viewModel::retry) {
                            Text("Retry", color = EsperColors.Cyan)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = temporaryLockIndicator != null,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            displayedLockIndicator?.let { indicator ->
                val unlocking = indicator == PlaybackLockIndicator.UNLOCK
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .then(
                            if (unlocking) {
                                Modifier.clickable {
                                    locked = false
                                    controlsVisible = true
                                    clearLockIndicator()
                                    markInteraction()
                                }
                            } else {
                                Modifier
                            },
                        )
                        .semantics {
                            contentDescription = if (unlocking) "Unlock player controls" else "Playback locked"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    EsperIcon(
                        if (unlocking) EsperGlyph.UNLOCK else EsperGlyph.LOCK,
                        null,
                        Modifier.size(24.dp),
                        EsperColors.Text,
                    )
                }
            }
        }

        PlayerSubtitleOverlay(
            mediaSubtitleText = null,
            externalSubtitleText = viewModel.externalSubtitleText,
            useExternalSubtitle = state.isExternalSubtitleActive,
            videoFrameBounds = videoFrameBounds,
            viewportHeightPx = viewportHeightPx,
            controlsDisplayed = controlsDisplayed,
            compact = compact,
            settings = playerSettings,
        )

        PartyToastOverlay()

        var shownFeedback by remember { mutableStateOf<GestureFeedback?>(null) }
        LaunchedEffect(gestureFeedback) {
            gestureFeedback?.let { shownFeedback = it }
        }
        AnimatedVisibility(
            visible = gestureFeedback != null,
            enter = fadeIn(tween(90)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            shownFeedback?.let { PlayerGestureOverlay(feedback = it, modifier = Modifier.fillMaxSize()) }
        }

        state.unsupportedVideoFormat?.takeIf { !inPip }?.let { format ->
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "This phone can't show this video",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Format: $format. The sound still plays.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent.createChooser(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW)
                                            .setDataAndType(Uri.parse(activeUri), "video/*")
                                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                        "Open with",
                                    ),
                                )
                            }
                        },
                    ) { Text("Open in another player", color = EsperColors.Cyan) }
                }
            }
        }

        state.resumedFromMs?.takeIf { !inPip }?.let { resumedAt ->
            LaunchedEffect(resumedAt) {
                delay(5_000)
                viewModel.dismissResume()
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomStart)
                    .padding(
                        start = 16.dp,
                        bottom = animateDpAsState(
                            if (controlsDisplayed) 130.dp else 24.dp,
                            tween(220),
                            label = "resumePad",
                        ).value,
                    ),
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Resumed at ${formatTime(resumedAt)}", Modifier.padding(start = 14.dp), color = Color.White)
                    TextButton(onClick = viewModel::startOver) { Text("Start over", color = EsperColors.Cyan) }
                }
            }
        }

        screenshotMessage?.let { message ->
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(
                    bottom = animateDpAsState(
                        if (controlsDisplayed) { if (compact) 150.dp else 175.dp } else 24.dp,
                        tween(220),
                        label = "shotPad",
                    ).value,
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
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text(if (dialog == TrackDialog.AUDIO) "Audio tracks" else "Subtitles")
            },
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
                        TextButton(
                            onClick = {
                                showTrackDialog = null
                                showOnlineSubtitles = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Find subtitles online")
                        }
                        (externalSubtitleError ?: state.externalSubtitleError)?.let {
                            Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.externalSubtitleDelaySupported) {
                            Text(
                                "Delay ${state.subtitleDelayMs} ms",
                                color = EsperColors.Text,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Slider(
                                value = state.subtitleDelayMs.toFloat(),
                                onValueChange = { value ->
                                    viewModel.updateSubtitleDelay((value / 250f).roundToInt() * 250)
                                },
                                onValueChangeFinished = viewModel::persistSubtitleDelay,
                                valueRange = -10_000f..10_000f,
                                steps = 79,
                                colors = playerSliderColors(),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        viewModel.setSubtitleDelay(state.subtitleDelayMs - 250)
                                    },
                                ) { Text("−250 ms") }
                                TextButton(onClick = { viewModel.setSubtitleDelay(0) }) { Text("Reset") }
                                TextButton(
                                    onClick = {
                                        viewModel.setSubtitleDelay(state.subtitleDelayMs + 250)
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
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Playback speed")
            },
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
                                viewModel.chooseSpeed(speed)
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


    if (showVideoAdjustmentDialog) {
        AlertDialog(
            onDismissRequest = {
                persistVideoAdjustment()
                showVideoAdjustmentDialog = false
                markInteraction()
            },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Video size and position")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Zoom · ${"%.0f".format(videoZoom * 100f)}%",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = videoZoom,
                        onValueChange = { videoZoom = it },
                        onValueChangeFinished = ::persistVideoAdjustment,
                        valueRange = 0.5f..3f,
                        colors = playerSliderColors(),
                    )
                    Text(
                        "Horizontal position · ${(videoHorizontalPosition * 100).roundToInt()}%",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = videoHorizontalPosition,
                        onValueChange = { videoHorizontalPosition = it },
                        onValueChangeFinished = ::persistVideoAdjustment,
                        valueRange = -1f..1f,
                        colors = playerSliderColors(),
                    )
                    Text(
                        "Vertical position · ${(videoVerticalPosition * 100).roundToInt()}%",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = videoVerticalPosition,
                        onValueChange = { videoVerticalPosition = it },
                        onValueChangeFinished = ::persistVideoAdjustment,
                        valueRange = -1f..1f,
                        colors = playerSliderColors(),
                    )
                    Text(
                        "Position limits keep part of the picture visible. Adjustments affect the video only.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = ::resetVideoAdjustment) { Text("Reset") }
                    TextButton(
                        onClick = {
                            persistVideoAdjustment()
                            showVideoAdjustmentDialog = false
                            markInteraction()
                        },
                    ) { Text("Done") }
                }
            },
        )
    }

    if (showSubtitleStyleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleStyleDialog = false },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Subtitle appearance")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Font size · ${playerSettings.subtitleFontSizeSp.roundToInt()} sp",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = playerSettings.subtitleFontSizeSp,
                        onValueChange = { size ->
                            viewModel.updatePlayerSettings { it.copy(subtitleFontSizeSp = size) }
                        },
                        valueRange = 14f..42f,
                        colors = playerSliderColors(),
                    )
                    SettingsChoiceRow(
                        title = "Font family",
                        options = listOf(
                            "default" to "Default",
                            "sans_serif" to "Sans",
                            "serif" to "Serif",
                            "monospace" to "Mono",
                        ),
                        selected = playerSettings.subtitleFontFamily,
                        onSelect = { family ->
                            viewModel.updatePlayerSettings { it.copy(subtitleFontFamily = family) }
                        },
                    )
                    SettingsChoiceRow(
                        title = "Text color",
                        options = listOf(
                            "white" to "White",
                            "yellow" to "Yellow",
                            "cyan" to "Cyan",
                            "red" to "Red",
                            "green" to "Green",
                        ),
                        selected = playerSettings.subtitleTextColor,
                        onSelect = { color ->
                            viewModel.updatePlayerSettings { it.copy(subtitleTextColor = color) }
                        },
                    )
                    SettingsChoiceRow(
                        title = "Background color",
                        options = listOf(
                            "black" to "Black",
                            "charcoal" to "Charcoal",
                            "navy" to "Navy",
                            "purple" to "Purple",
                        ),
                        selected = playerSettings.subtitleBackgroundColor,
                        onSelect = { color ->
                            viewModel.updatePlayerSettings { it.copy(subtitleBackgroundColor = color) }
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
                        valueRange = 0f..1f,
                        colors = playerSliderColors(),
                    )
                    Text(
                        "Text outline · ${playerSettings.subtitleOutlineWidthDp.roundToInt()} dp",
                        color = EsperColors.Muted,
                    )
                    Slider(
                        value = playerSettings.subtitleOutlineWidthDp,
                        onValueChange = { width ->
                            viewModel.updatePlayerSettings { it.copy(subtitleOutlineWidthDp = width) }
                        },
                        valueRange = 0f..4f,
                        colors = playerSliderColors(),
                    )
                    SettingsChoiceRow(
                        title = "Outline color",
                        options = listOf("black" to "Black", "white" to "White", "yellow" to "Yellow"),
                        selected = playerSettings.subtitleOutlineColor,
                        onSelect = { color ->
                            viewModel.updatePlayerSettings { it.copy(subtitleOutlineColor = color) }
                        },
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
                    SettingsToggleRow(
                        "Enable subtitles by default",
                        playerSettings.subtitlesEnabledByDefault,
                    ) { enabled ->
                        viewModel.updatePlayerSettings { it.copy(subtitlesEnabledByDefault = enabled) }
                    }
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
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Player settings")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                PlayerSettingsPanel(
                    settings = playerSettings,
                    onUpdate = viewModel::updatePlayerSettings,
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
            ApplyPlayerDialogSystemBars(true, activity)
            PlaybackQueueContent(
                queue = state.playbackQueue,
                isTvEpisode = state.episodeInfo != null,
                currentMediaFileId = activeMediaFileId,
                onSelect = { item ->
                    showQueueSheet = false
                    if (item.mediaFile.id != activeMediaFileId) playMedia(item.mediaFile)
                },
            )
        }
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Sleep timer")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column {
                    listOf(15, 30, 45, 60, 90).forEach { minutes ->
                        TrackChoice(
                            label = "$minutes minutes",
                            selected = false,
                            onClick = {
                                viewModel.setSleepTimer(minutes)
                                showSleepDialog = false
                            },
                        )
                    }
                    if (state.sleepRemainingMs != null) {
                        TrackChoice(
                            label = "Turn off timer",
                            selected = false,
                            onClick = {
                                viewModel.setSleepTimer(null)
                                showSleepDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSleepDialog = false }) { Text("Close") } },
        )
    }

    if (showCastDialog) {
        AlertDialog(
            onDismissRequest = { showCastDialog = false },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Screen mirroring")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column {
                    TrackChoice(
                        label = "Both screens (mirror)",
                        selected = !tvOnlyMode,
                        details = "Phone and TV show the same picture",
                        onClick = {
                            tvOnlyMode = false
                            showCastDialog = false
                            ScreenMirror.open(context)
                        },
                    )
                    TrackChoice(
                        label = "TV only",
                        selected = tvOnlyMode,
                        details = "Video plays on the TV, phone keeps the controls",
                        onClick = {
                            showCastDialog = false
                            if (TvPresentation.findDisplay(context) != null) {
                                tvOnlyMode = true
                            } else {
                                ScreenMirror.open(context)
                            }
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showCastDialog = false }) { Text("Close") } },
        )
    }

    if (showOnlineSubtitles) {
        OnlineSubtitleDialog(
            initialQuery = state.episodeInfo?.showTitle ?: state.mediaTitle
                ?: activeTitle.substringBeforeLast('.').replace('.', ' ').replace('_', ' ').trim(),
            season = state.episodeInfo?.seasonNumber,
            episode = state.episodeInfo?.episodeNumber,
            activity = activity,
            onSubtitleReady = { subtitleUri, mimeType, label ->
                viewModel.addExternalSubtitle(subtitleUri, mimeType, label)
                markInteraction()
            },
            onDismiss = { showOnlineSubtitles = false },
        )
    }

    if (showPartyDialog) {
        PartyChatDialog(activity = activity, onDismiss = { showPartyDialog = false })
    }

    if (state.networkWatchPrompt && !inPip) {
        NetworkWatchDialog(
            viewModel = viewModel,
            suggestedTitle = activeTitle,
            activity = activity,
            onDismiss = viewModel::dismissNetworkWatchPrompt,
        )
    }

    if (showInfoDialog) {
        val info = remember(state.trackRevision, state.playbackSpeed, state.positionMs, state.durationMs) {
            viewModel.playbackInformation()
        }
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Playback information")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        state.episodeInfo?.showTitle ?: state.mediaTitle ?: activeTitle,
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
private fun NetworkWatchDialog(
    viewModel: PlayerViewModel,
    suggestedTitle: String,
    activity: Activity?,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var isMovie by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable {
        mutableStateOf(suggestedTitle.substringBeforeLast('.').replace('.', ' ').replace('_', ' ').trim())
    }
    var seasonText by rememberSaveable { mutableStateOf("1") }
    var episodeText by rememberSaveable { mutableStateOf("1") }
    var results by remember { mutableStateOf<List<TmdbCandidate>>(emptyList()) }
    var selected by remember { mutableStateOf<TmdbCandidate?>(null) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmHint by remember { mutableStateOf<NetworkWatchHint?>(null) }
    var checking by remember { mutableStateOf(true) }

    fun search() {
        val text = query.trim()
        if (text.isEmpty() || loading) return
        loading = true
        error = null
        selected = null
        scope.launch {
            try {
                results = viewModel.searchNetworkTitle(text, isMovie)
                if (results.isEmpty()) error = "No matches found. Try a different title."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                results = emptyList()
                error = failure.message ?: "The search failed."
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(Unit) {
        val hint = viewModel.guessNetworkWatch()
        if (hint != null) {
            isMovie = hint.isMovie
            query = hint.title
            hint.seasonNumber?.let { seasonText = it.toString() }
            hint.episodeNumber?.let { episodeText = it.toString() }
        }
        checking = false
        if (hint?.candidate != null) confirmHint = hint else search()
    }

    val seasonNumber = seasonText.toIntOrNull()?.takeIf { it >= 0 }
    val episodeNumber = episodeText.toIntOrNull()?.takeIf { it > 0 }
    val pendingHint = confirmHint
    val pendingMatch = pendingHint?.candidate
    if (pendingHint != null && pendingMatch != null) {
        AlertDialog(
            onDismissRequest = { if (!saving) onDismiss() },
            title = {
                ApplyPlayerDialogSystemBars(true, activity)
                Text("Did you watch this?")
            },
            containerColor = EsperColors.Surface,
            titleContentColor = EsperColors.Text,
            textContentColor = EsperColors.Text,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        pendingMatch.year?.let { "${pendingMatch.title} ($it)" } ?: pendingMatch.title,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (!pendingHint.isMovie) {
                        Text(
                            "Season ${pendingHint.seasonNumber ?: 0} · Episode ${pendingHint.episodeNumber ?: 0}",
                            color = EsperColors.Muted,
                        )
                    }
                    pendingMatch.overview?.take(160)?.let {
                        Text(it, color = EsperColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    error?.let {
                        Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "Yes adds it to your history and the Trakt sync page.",
                        color = EsperColors.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        scope.launch {
                            saving = true
                            val saved = viewModel.recordNetworkWatch(
                                NetworkWatchSelection(
                                    candidate = pendingMatch,
                                    isMovie = pendingHint.isMovie,
                                    seasonNumber = pendingHint.seasonNumber ?: 0,
                                    episodeNumber = pendingHint.episodeNumber ?: 0,
                                ),
                            )
                            saving = false
                            if (saved) onDismiss() else error = "Could not save this watch."
                        }
                    },
                ) { Text(if (saving) "Saving…" else "Yes, add to history") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            confirmHint = null
                            search()
                        },
                    ) { Text("Search instead") }
                    TextButton(enabled = !saving, onClick = onDismiss) { Text("Skip") }
                }
            },
        )
        return
    }
    if (checking) return
    val canSave = selected != null && !saving &&
        (isMovie || (seasonNumber != null && episodeNumber != null))

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = {
            ApplyPlayerDialogSystemBars(true, activity)
            Text("What did you watch?")
        },
        containerColor = EsperColors.Surface,
        titleContentColor = EsperColors.Text,
        textContentColor = EsperColors.Text,
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "It will be added to your history and appear on the Trakt sync page.",
                    color = EsperColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
                SettingsChoiceRow(
                    title = "Type",
                    options = listOf("movie" to "Movie", "tv" to "TV show"),
                    selected = if (isMovie) "movie" else "tv",
                    onSelect = { type ->
                        isMovie = type == "movie"
                        results = emptyList()
                        selected = null
                        error = null
                    },
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { search() }, enabled = !loading) {
                    Text(if (loading) "Searching…" else "Search")
                }
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = EsperColors.Cyan,
                        strokeWidth = 2.dp,
                    )
                }
                error?.let {
                    Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                }
                results.take(6).forEach { candidate ->
                    TrackChoice(
                        label = candidate.year?.let { "${candidate.title} ($it)" } ?: candidate.title,
                        selected = selected?.id == candidate.id,
                        onClick = { selected = candidate },
                        details = candidate.overview?.take(90),
                    )
                }
                if (!isMovie && selected != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = seasonText,
                            onValueChange = { seasonText = it.filter(Char::isDigit).take(3) },
                            singleLine = true,
                            label = { Text("Season") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = episodeText,
                            onValueChange = { episodeText = it.filter(Char::isDigit).take(4) },
                            singleLine = true,
                            label = { Text("Episode") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    selected?.let { candidate ->
                        scope.launch {
                            saving = true
                            val saved = viewModel.recordNetworkWatch(
                                NetworkWatchSelection(
                                    candidate = candidate,
                                    isMovie = isMovie,
                                    seasonNumber = seasonNumber ?: 0,
                                    episodeNumber = episodeNumber ?: 0,
                                ),
                            )
                            saving = false
                            if (saved) onDismiss() else error = "Could not save this watch."
                        }
                    }
                },
            ) { Text(if (saving) "Saving…" else "Add to history") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Skip") }
        },
    )
}

@Composable
private fun PlayerSubtitleOverlay(
    mediaSubtitleText: String?,
    externalSubtitleText: StateFlow<String?>,
    useExternalSubtitle: Boolean,
    videoFrameBounds: PlayerVideoFrameBounds?,
    viewportHeightPx: Float,
    controlsDisplayed: Boolean,
    compact: Boolean,
    settings: PlayerSettings,
) {
    val externalText by externalSubtitleText.collectAsStateWithLifecycle()
    val subtitle = if (useExternalSubtitle) externalText else mediaSubtitleText
    val outlineWidthPx = with(LocalDensity.current) { settings.subtitleOutlineWidthDp.dp.toPx() }
    val density = LocalDensity.current
    val bounds = videoFrameBounds
    if (subtitle.isNullOrBlank() || bounds == null) return

    val frameLeft = with(density) { bounds.leftPx.toDp() }
    val frameTop = with(density) { bounds.topPx.toDp() }
    val frameWidth = with(density) { bounds.widthPx.toDp() }
    val frameHeight = with(density) { bounds.heightPx.toDp() }
    val subtitlePosition = settings.subtitleVerticalPosition
        .takeIf(Float::isFinite)
        ?.coerceIn(0.05f, 0.45f)
        ?: 0.14f
    val controlsHeight = if (controlsDisplayed) {
        if (compact) 110.dp else 130.dp
    } else {
        0.dp
    }
    val controlsClearance = with(density) {
        playerSubtitleControlClearancePx(
            frameBottomPx = bounds.bottomPx,
            viewportHeightPx = viewportHeightPx,
            controlBarHeightPx = controlsHeight.toPx(),
            gapPx = 8.dp.toPx(),
        ).toDp()
    }
    val bottomPadding = maxOf(frameHeight * subtitlePosition, controlsClearance)
    val animatedBottomPadding by animateDpAsState(bottomPadding, tween(200), label = "subPad")
    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .absoluteOffset(x = frameLeft, y = frameTop)
                .size(width = frameWidth, height = frameHeight),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier.padding(
                    start = 24.dp,
                    end = 24.dp,
                    bottom = animatedBottomPadding,
                ),
                color = subtitleBackgroundColor(settings.subtitleBackgroundColor)
                    .copy(alpha = settings.subtitleBackgroundOpacity),
                shape = RoundedCornerShape(6.dp),
            ) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    if (outlineWidthPx > 0f) {
                        Text(
                            subtitle,
                            color = subtitleColor(settings.subtitleOutlineColor),
                            fontSize = settings.subtitleFontSizeSp.sp,
                            fontFamily = subtitleFontFamily(settings.subtitleFontFamily),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            style = TextStyle(drawStyle = Stroke(width = outlineWidthPx)),
                        )
                    }
                    Text(
                        subtitle,
                        color = subtitleColor(settings.subtitleTextColor),
                        fontSize = settings.subtitleFontSizeSp.sp,
                        fontFamily = subtitleFontFamily(settings.subtitleFontFamily),
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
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
}

@Composable
private fun PlayerGestureOverlay(feedback: GestureFeedback, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (feedback.gesture == PlayerGesture.SEEK && '·' in feedback.label) {
            val shadow = TextStyle(shadow = Shadow(Color.Black, Offset(1f, 2f), 6f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(feedback.label.substringAfter(" · "), color = Color.White, fontSize = 40.sp, style = shadow)
                Text("[${feedback.label.substringBefore(" · ")}]", color = Color.White, fontSize = 20.sp, style = shadow)
            }
        } else when (feedback.gesture) {
            PlayerGesture.SEEK -> {
                val reverse = feedback.label.startsWith("−")
                Surface(
                    modifier = Modifier
                        .align(if (reverse) Alignment.CenterStart else Alignment.CenterEnd)
                        .fillMaxWidth(0.38f)
                        .padding(horizontal = 20.dp),
                    color = Color.Black.copy(alpha = 0.34f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Column(
                        Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(2) {
                                EsperIcon(
                                    if (reverse) EsperGlyph.REWIND else EsperGlyph.FORWARD,
                                    null,
                                    Modifier.size(24.dp),
                                    EsperColors.Text,
                                )
                            }
                        }
                        Text(
                            feedback.label,
                            color = EsperColors.Text,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                        )
                    }
                }
            }
            PlayerGesture.BRIGHTNESS, PlayerGesture.VOLUME -> {
                val brightness = feedback.gesture == PlayerGesture.BRIGHTNESS
                val progress = feedback.progress?.coerceIn(0f, 1f) ?: 0f
                Surface(
                    modifier = Modifier
                        .align(if (brightness) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 24.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!brightness) {
                            GestureLevelMeter(
                                value = progress,
                                label = feedback.label.substringAfterLast(' '),
                                glyph = EsperGlyph.VOLUME,
                                title = "VOLUME",
                            )
                        } else {
                            GestureLevelMeter(
                                value = progress,
                                label = feedback.label.substringAfterLast(' '),
                                glyph = EsperGlyph.BRIGHTNESS,
                                title = null,
                            )
                        }
                    }
                }
            }
            null -> {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        feedback.label,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        color = EsperColors.Text,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun GestureLevelMeter(
    value: Float,
    label: String,
    glyph: EsperGlyph,
    title: String?,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = EsperColors.Text, style = MaterialTheme.typography.labelMedium)
        Box(
            Modifier
                .padding(vertical = 6.dp)
                .size(width = 14.dp, height = 112.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(EsperColors.SurfaceHigh),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(value)
                    .background(EsperColors.Cyan),
            )
        }
        EsperIcon(glyph, title, Modifier.size(22.dp), EsperColors.Text)
    }
}

// Player controls overlay (MX-style layout).
@Composable
private fun PlayerControlsOverlay(
    hasLibraryItem: Boolean,
    title: String,
    episodeLine: String?,
    isTvEpisode: Boolean,
    statePosition: Long,
    duration: Long,
    currentMediaFileId: Long?,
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
    tracksExpanded: Boolean,
    subtitleFontSizeSp: Float,
    showRemainingTime: Boolean,
    episodeCount: Int,
    sliderPosition: Long,
    fitMode: ScreenFitMode,
    onBack: () -> Unit,
    onMoreClick: () -> Unit,
    onMoreDismiss: () -> Unit,
    onTracksMenuClick: () -> Unit,
    onTracksMenuDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onPrevious: (MediaFile?) -> Unit,
    onSpeed: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onNext: (MediaFile?) -> Unit,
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
    onOpenVideoAdjustment: () -> Unit,
    onToggleRemainingTime: () -> Unit,
    onMoreInteraction: () -> Unit,
    rotationLocked: Boolean,
    onRotateLock: () -> Unit,
    onScreenshot: () -> Unit,
    voiceBoost: Boolean,
    onToggleVoiceBoost: () -> Unit,
    partyActive: Boolean,
    onOpenParty: () -> Unit,
    castActive: Boolean,
    castConnected: Boolean,
    onOpenCast: () -> Unit,
    onCastLongPress: () -> Unit,
    loopLabel: String,
    sleepRemainingMs: Long?,
    onCycleLoop: () -> Unit,
    onOpenSleep: () -> Unit,
) {
    val remaining = (duration - statePosition).coerceAtLeast(0)
    val currentQueueIndex = playbackQueue.indexOfFirst { it.mediaFile.id == currentMediaFileId }
    val previousQueueItem = playbackQueue.getOrNull(currentQueueIndex - 1)
    val nextQueueItem = playbackQueue.getOrNull(currentQueueIndex + 1)
    val nextEpisodeQueueItem = playbackQueue.firstOrNull { it.mediaFile.id == nextEpisode?.id }
    val nextMediaFile = nextEpisode ?: nextQueueItem?.mediaFile
    val previousMediaFile = previousEpisode ?: previousQueueItem?.mediaFile
    val nextEpisodeLabel = nextEpisodeQueueItem?.subtitle
        ?: nextEpisode?.displayName?.substringBeforeLast('.')
        ?: nextQueueItem?.subtitle
        ?: nextQueueItem?.title
    val watchState = when {
        status == null -> WatchState.NONE
        status.isWatched -> WatchState.FINISHED
        else -> WatchState.ACTIVE
    }
    val context = LocalContext.current

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(150.dp).background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.82f), Color.Black.copy(alpha = 0.35f), Color.Transparent),
                ),
            ),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (compact) 110.dp else 130.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f), Color.Black.copy(alpha = 0.9f)),
                    ),
                ),
        )

        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerGlyphButton(EsperGlyph.BACK, "Back", onBack)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    episodeLine?.let {
                        Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PlayerGlyphButton(EsperGlyph.VOLUME, "Audio tracks", onAudio)
                PlayerGlyphButton(EsperGlyph.CAPTIONS, "Subtitles", onSubtitles)
                if (playbackQueue.size > 1 || isTvEpisode) {
                    PlayerGlyphButton(EsperGlyph.QUEUE, "Playback queue", onOpenQueue)
                }
                PlayerAssetButton(R.drawable.vlc_player_more, "More options", onMoreClick, iconSize = 24.dp)
            }
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MxRoundButton("Playback speed", onSpeed) {
                    Text("${speed}×", color = Color.White, fontSize = 11.sp)
                }
                MxRoundButton(
                    label = if (rotationLocked) "Rotation locked. Tap to unlock" else "Rotate. Hold to lock landscape",
                    onClick = onToggleFullscreen,
                    onLongClick = onRotateLock,
                    highlighted = rotationLocked,
                ) {
                    Image(
                        painterResource(R.drawable.vlc_player_rotate), null, Modifier.size(22.dp),
                        colorFilter = ColorFilter.tint(Color.White),
                    )
                }
                MxRoundButton("Screenshot", onScreenshot) {
                    EsperIcon(EsperGlyph.SCREENSHOT, null, Modifier.size(20.dp), Color.White)
                }

                MxRoundButton("Picture in picture", {
                    runCatching {
                        (context as? Activity)?.enterPictureInPictureMode(
                            android.app.PictureInPictureParams.Builder()
                                .setAspectRatio(android.util.Rational(16, 9)).build(),
                        )
                    }
                }) { EsperIcon(EsperGlyph.PIP, null, Modifier.size(20.dp), Color.White) }

                MxRoundButton(
                    label = if (voiceBoost) "Voice boost on. Tap to turn off" else "Voice boost off. Tap to turn on",
                    onClick = onToggleVoiceBoost,
                    highlighted = voiceBoost,
                ) {
                    val barColor = if (voiceBoost) EsperColors.Cyan else Color.White
                    Canvas(Modifier.size(20.dp)) {
                        val heights = listOf(0.35f, 0.7f, 1f, 0.7f, 0.35f)
                        val gap = size.width / heights.size
                        heights.forEachIndexed { index, fraction ->
                            val x = gap * (index + 0.5f)
                            val half = size.height * fraction / 2f
                            drawLine(
                                color = barColor,
                                start = Offset(x, size.height / 2f - half),
                                end = Offset(x, size.height / 2f + half),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                MxRoundButton(
                    label = when {
                        !castConnected -> "Screen mirroring. Tap to connect"
                        castActive -> "Playing on TV only. Tap for both screens. Hold to disconnect"
                        else -> "Mirroring both screens. Tap for TV only. Hold to disconnect"
                    },
                    onClick = onOpenCast,
                    onLongClick = if (castConnected) onCastLongPress else null,
                    highlighted = castConnected,
                ) {
                    EsperIcon(
                        EsperGlyph.TV, null, Modifier.size(20.dp),
                        if (castActive) EsperColors.Cyan else Color.White,
                    )
                }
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
                        TextButton(onClick = { onNext(nextEpisode) }) {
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
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = if (compact) 4.dp else 12.dp),
        ) {
            if (!ended && nextEpisode != null && remaining in 1..15_000) {
                TextButton(onClick = { onNext(nextEpisode) }, modifier = Modifier.align(Alignment.End)) {
                    Text("Next episode · ${nextEpisodeLabel ?: nextEpisode.displayName.substringBeforeLast('.')}")
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(sliderPosition), color = Color.White, fontSize = 12.sp)
                PlayerTimeline(
                    position = sliderPosition,
                    duration = duration,
                    episodeCount = episodeCount,
                    onSeekTo = onSeekTo,
                    onSeekFinished = onSeekFinished,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                )
                Text(
                    if (showRemainingTime) "−${formatTime(remaining)}" else formatTime(duration),
                    modifier = Modifier.clickable(onClick = onToggleRemainingTime),
                    color = Color.White,
                    fontSize = 12.sp,
                )
            }
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.align(Alignment.CenterStart)) {
                    PlayerGlyphButton(EsperGlyph.LOCK, "Lock controls", onToggleLock)
                }
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerAssetButton(
                        icon = if (previousMediaFile != null) R.drawable.vlc_player_previous else R.drawable.vlc_player_rewind,
                        label = if (previousMediaFile != null) "Previous" else "Rewind",
                        onClick = { if (previousMediaFile != null) onPrevious(previousMediaFile) else onRewind() },
                    )
                    PlayerAssetButton(
                        icon = if (playing && !ended) R.drawable.vlc_player_pause else R.drawable.vlc_player_play,
                        label = if (playing && !ended) "Pause" else "Play",
                        onClick = onPlayPause,
                        buttonSize = 56.dp,
                        iconSize = 44.dp,
                    )
                    PlayerAssetButton(
                        icon = if (nextMediaFile != null) R.drawable.vlc_player_next else R.drawable.vlc_player_forward,
                        label = if (nextMediaFile != null) "Next" else "Forward",
                        onClick = { if (nextMediaFile != null) onNext(nextMediaFile) else onForward() },
                    )
                }
                Box(Modifier.align(Alignment.CenterEnd)) {
                    PlayerAssetButton(R.drawable.vlc_player_ratio, "Screen fit", onOpenFit)
                }
            }
        }


        AnimatedVisibility(
            visible = moreExpanded,
            enter = fadeIn(tween(140)) + scaleIn(
                tween(160),
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                tween(110),
                targetScale = 0.95f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 56.dp),
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .heightIn(max = if (compact) 250.dp else 380.dp),
                color = EsperColors.Surface,
                shape = RoundedCornerShape(8.dp),
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DropdownMenuItem(
                        text = { Text("Playback speed · ${speed}×") },
                        onClick = { onMoreDismiss(); onOpenSpeed(); onMoreInteraction() },
                    )
                    if (playbackQueue.size > 1 || isTvEpisode) {
                        DropdownMenuItem(
                            text = { Text("Playback queue") },
                            onClick = {
                                onMoreDismiss()
                                onOpenQueue()
                                onMoreInteraction()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Subtitle appearance · ${subtitleFontSizeSp.roundToInt()} sp") },
                        onClick = { onMoreDismiss(); onOpenSubtitleStyle(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text(loopLabel) },
                        onClick = { onMoreDismiss(); onCycleLoop(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (sleepRemainingMs == null) {
                                    "Sleep timer"
                                } else {
                                    "Sleep timer · ${sleepRemainingMs / 60_000 + 1} min left"
                                },
                            )
                        },
                        onClick = { onMoreDismiss(); onOpenSleep(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Screen mirroring") },
                        onClick = { onMoreDismiss(); ScreenMirror.open(context); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Playback information") },
                        onClick = { onMoreDismiss(); onOpenInfo(); onMoreInteraction() },
                    )
                    DropdownMenuItem(
                        text = { Text("Player settings") },
                        onClick = { onMoreDismiss(); onOpenSettings(); onMoreInteraction() },
                    )
                    if (partyActive) {
                        DropdownMenuItem(
                            text = { Text("Watch party chat") },
                            onClick = { onMoreDismiss(); onOpenParty(); onMoreInteraction() },
                        )
                    }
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
                            onClick = {
                                onMoreDismiss()
                                onNext(nextEpisode)
                                onMoreInteraction()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Adjust video size and position") },
                        onClick = {
                            onOpenVideoAdjustment()
                            onMoreDismiss()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MxRoundButton(
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.86f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "press",
    )
    Box(
        Modifier.size(40.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clip(CircleShape)
            .background(
                if (highlighted) EsperColors.Cyan.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.45f),
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun PlayerAssetButton(
    icon: Int,
    label: String,
    onClick: () -> Unit,
    buttonSize: Dp = 48.dp,
    iconSize: Dp = 32.dp,
    overlayText: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.86f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "press",
    )
    Box(
        modifier = Modifier
            .size(buttonSize)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(targetState = icon, animationSpec = tween(160), label = "icon") { current ->
            Image(
                painter = painterResource(current),
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                colorFilter = ColorFilter.tint(EsperColors.Text),
            )
        }
        overlayText?.let {
            Text(
                it,
                modifier = Modifier.offset(y = 3.dp),
                color = EsperColors.Text,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun PlayerGlyphButton(glyph: EsperGlyph, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.86f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "press",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        EsperIcon(glyph, null, Modifier.size(24.dp), EsperColors.Text)
    }
}


@Composable
private fun PlayerTimeline(
    position: Long,
    duration: Long,
    episodeCount: Int,
    onSeekTo: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = duration > 0
    var dragging by remember { mutableStateOf(false) }
    val trackWidth by animateDpAsState(if (dragging) 5.dp else 2.dp, tween(120), label = "track")
    val thumbRadius by animateDpAsState(if (dragging) 8.dp else 4.dp, tween(120), label = "thumb")
    Box(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(duration, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    dragging = true
                    val inset = 8.dp.toPx()
                    val width = (size.width.toFloat() - inset * 2).coerceAtLeast(1f)
                    fun seekToX(x: Float) {
                        val fraction = ((x - inset) / width).coerceIn(0f, 1f)
                        onSeekTo((duration.toDouble() * fraction.toDouble()).roundToLong())
                    }
                    try {
                        seekToX(down.position.x)
                        var pressed = true
                        while (pressed) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            seekToX(change.position.x)
                            pressed = change.pressed
                        }
                    } finally {
                        dragging = false
                        onSeekFinished()
                    }
                }
            }
            .semantics {
                contentDescription = "Playback timeline, ${formatTime(position)} of ${formatTime(duration)}"
                val maximum = duration.toFloat().coerceAtLeast(1f)
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = position.toFloat().coerceIn(0f, maximum),
                    range = 0f..maximum,
                )
                setProgress { requested ->
                    if (!enabled) {
                        false
                    } else {
                        onSeekTo(requested.toDouble().coerceIn(0.0, duration.toDouble()).roundToLong())
                        onSeekFinished()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 8.dp.toPx()
            val centerY = size.height / 2f
            val startX = inset
            val endX = (size.width - inset).coerceAtLeast(startX)
            val fraction = if (duration > 0) {
                (position.toFloat() / duration).coerceIn(0f, 1f)
            } else {
                0f
            }
            val progressX = startX + (endX - startX) * fraction
            drawLine(
                color = EsperColors.Text.copy(alpha = 0.38f),
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackWidth.toPx(),
                cap = StrokeCap.Round,
            )
            if (fraction > 0f) {
                drawLine(
                    color = EsperColors.Cyan,
                    start = Offset(startX, centerY),
                    end = Offset(progressX, centerY),
                    strokeWidth = trackWidth.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            if (duration > 0 && episodeCount > 1) {
                for (boundary in 1 until episodeCount) {
                    val boundaryX = startX + (endX - startX) * boundary / episodeCount
                    drawCircle(
                        color = EsperColors.Cyan.copy(alpha = 0.78f),
                        radius = 2.dp.toPx(),
                        center = Offset(boundaryX, centerY),
                    )
                }
            }
            drawCircle(
                color = EsperColors.Text,
                radius = thumbRadius.toPx(),
                center = Offset(progressX, centerY),
            )
        }
    }
}

@Composable
internal fun TrackChoice(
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


private fun subtitleColor(color: String): Color =
    when (color) {
        "yellow" -> Color(0xFFFFE08A)
        "cyan" -> EsperColors.Cyan
        "red" -> Color(0xFFFF6B6B)
        "green" -> Color(0xFF8EE6A0)
        "black" -> Color.Black
        else -> Color.White
    }

private fun subtitleBackgroundColor(color: String): Color =
    when (color) {
        "charcoal" -> Color(0xFF303030)
        "navy" -> Color(0xFF10243A)
        "purple" -> Color(0xFF38223F)
        else -> Color.Black
    }

private fun subtitleFontFamily(family: String): FontFamily =
    when (family) {
        "sans_serif" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        "monospace" -> FontFamily.Monospace
        else -> FontFamily.Default
    }

private fun loopLabel(start: Long?, end: Long?): String = when {
    start == null -> "A-B repeat · set start (A)"
    end == null -> "A-B repeat · A at ${formatTime(start)}, tap to set end (B)"
    else -> "A-B repeat · ${formatTime(start)} to ${formatTime(end)}, tap to clear"
}

private fun episodeLine(info: com.thepsychof.esper.data.EpisodePlaybackInfo): String {
    val coordinate = if (info.additionalEpisodeNumbers.isNotEmpty()) {
        seasonEpisodeIdentifier(info.seasonNumber, info.episodeNumber, info.additionalEpisodeNumbers)
    } else {
        val season = info.seasonNumber?.let { "S${it.toString().padStart(2, '0')}" }
        val episode = episodeIdentifier(info.episodeNumber)
        listOfNotNull(season, episode).joinToString(" · ")
    }
    return listOfNotNull(coordinate, info.episodeTitle).joinToString(" · ")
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

internal fun formatTime(timeMs: Long): String {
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


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun EmbeddedSubtitles(
    cueFlow: StateFlow<List<Cue>>,
    settings: PlayerSettings,
    bounds: PlayerVideoFrameBounds?,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    controlsDisplayed: Boolean,
    inPip: Boolean,
) {
    val cues by cueFlow.collectAsStateWithLifecycle()
    val bottomFraction by animateFloatAsState(
        if (controlsDisplayed) maxOf(settings.subtitleVerticalPosition, 0.3f)
        else settings.subtitleVerticalPosition,
        tween(200),
        label = "subFraction",
    )
    if (bounds == null) return
    val left = bounds.leftPx.coerceAtLeast(0f)
    val top = bounds.topPx.coerceAtLeast(0f)
    val modifier = with(LocalDensity.current) {
        Modifier.absoluteOffset(left.toDp(), top.toDp()).size(
            (minOf(bounds.rightPx, viewportWidthPx) - left).coerceAtLeast(0f).toDp(),
            (minOf(bounds.bottomPx, viewportHeightPx) - top).coerceAtLeast(0f).toDp(),
        )
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { SubtitleView(it) },
            modifier = modifier,
            update = { view ->
                view.setStyle(
                    CaptionStyleCompat(
                        subtitleColor(settings.subtitleTextColor).toArgb(),
                        subtitleBackgroundColor(settings.subtitleBackgroundColor)
                            .copy(alpha = settings.subtitleBackgroundOpacity).toArgb(),
                        android.graphics.Color.TRANSPARENT,
                        when {
                            settings.subtitleOutlineWidthDp > 0f -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            settings.subtitleShadowEnabled -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            else -> CaptionStyleCompat.EDGE_TYPE_NONE
                        },
                        subtitleColor(settings.subtitleOutlineColor).toArgb(),
                        when (settings.subtitleFontFamily) {
                            "serif" -> android.graphics.Typeface.SERIF
                            "monospace" -> android.graphics.Typeface.MONOSPACE
                            "sans_serif" -> android.graphics.Typeface.SANS_SERIF
                            else -> null
                        },
                    ),
                )
                if (inPip) {
                    view.setFractionalTextSize(0.07f)
                } else {
                    view.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, settings.subtitleFontSizeSp)
                }
                view.setBottomPaddingFraction(bottomFraction)
                view.setCues(cues)
            },
        )
    }
}