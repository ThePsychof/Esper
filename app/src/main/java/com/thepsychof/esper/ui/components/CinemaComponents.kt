package com.thepsychof.esper.ui.components

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.thepsychof.esper.data.TmdbArtworkCache
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.EsperGlass
import com.thepsychof.esper.ui.theme.EsperHudShape
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import java.io.IOException

@Composable
fun ArtworkImage(
    request: ArtworkRequest,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showFallbackTitle: Boolean = true,
) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val isVisible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    var bitmap by remember(
        request.metadataUrl,
        request.title,
        request.layout,
        request.mediaFileId,
        request.episodeNumber,
    ) {
        mutableStateOf<Bitmap?>(null)
    }
    var isFallback by remember { mutableStateOf(false) }

    LaunchedEffect(
        request.metadataUrl,
        request.title,
        request.layout,
        request.mediaFileId,
        request.episodeNumber,
        isVisible,
    ) {
        if (!isVisible) {
            bitmap = null
            return@LaunchedEffect
        }
        val url = request.metadataUrl
        val remoteBitmap = if (url == null) {
            null
        } else {
            val mediaFileId = request.mediaFileId
            if (mediaFileId == null) {
                Log.w("EsperArtwork", "TMDB artwork request had no local media owner.")
                null
            } else {
                try {
                    TmdbArtworkCache.get(context).load(mediaFileId, url)
                } catch (error: IOException) {
                    Log.w("EsperArtwork", "Could not load persisted TMDB artwork.", error)
                    null
                }
            }
        }
        val shown = remoteBitmap ?: NeonTitleCardRenderer.loadOrCreate(context, request)
        isFallback = remoteBitmap == null
        bitmap = shown
    }

    Box(
        modifier
            .clip(EsperHudShape)
            .background(
                Brush.linearGradient(
                    listOf(EsperColors.SurfaceHigh, EsperColors.BackgroundElevated, EsperColors.Surface),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val loadedBitmap = bitmap
        if (loadedBitmap == null) {
            val pulse = rememberInfiniteTransition(label = "artPulse")
            val pulseAlpha by pulse.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "artAlpha",
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = pulseAlpha }
                    .background(EsperColors.BackgroundElevated),
            )
        } else {
            Crossfade(
                targetState = loadedBitmap,
                animationSpec = tween(500),
                label = "artwork-crossfade",
            ) { visibleBitmap ->
                Image(
                    painter = BitmapPainter(visibleBitmap.asImageBitmap()),
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    title: String,
    subtitle: String?,
    artwork: ArtworkRequest,
    watched: Boolean,
    progress: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityLabel: String? = null,
    menu: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "posterPress",
    )
    val animatedProgress by animateFloatAsState(
        progress?.coerceIn(0f, 1f) ?: 0f,
        tween(500),
        label = "posterProgress",
    )
    Column(
        modifier
            .widthPoster()
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = menu?.let {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                },
            )
            .semantics { contentDescription = accessibilityLabel ?: "Open $title details" },
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(EsperHudShape)
                .background(EsperColors.Surface)
                .border(1.dp, EsperGlass.Edge, EsperHudShape)
                .then(
                    if (progress != null) {
                        Modifier.drawWithContent {
                            drawContent()
                            val barHeight = 4.dp.toPx()
                            val inset = 12.dp.toPx()
                            val top = size.height - barHeight - 10.dp.toPx()
                            val track = size.width - inset * 2
                            val corner = androidx.compose.ui.geometry.CornerRadius(barHeight / 2)
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.55f),
                                topLeft = androidx.compose.ui.geometry.Offset(inset, top),
                                size = androidx.compose.ui.geometry.Size(track, barHeight),
                                cornerRadius = corner,
                            )
                            drawRoundRect(
                                brush = EsperGlass.Accent,
                                topLeft = androidx.compose.ui.geometry.Offset(inset, top),
                                size = androidx.compose.ui.geometry.Size(track * animatedProgress, barHeight),
                                cornerRadius = corner,
                            )
                        }
                    } else Modifier
                ),
        ) {
            ArtworkImage(
                request = artwork,
                contentDescription = "$title poster",
                modifier = Modifier.fillMaxSize(),
            )
            this@Column.AnimatedVisibility(
                visible = watched,
                enter = fadeIn(tween(200)) + scaleIn(
                    animationSpec = spring(dampingRatio = 0.6f),
                    initialScale = 0.5f,
                ),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.5f),
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Surface(
                    modifier = Modifier.padding(8.dp),
                    color = EsperColors.Background.copy(alpha = 0.78f),
                    shape = androidx.compose.foundation.shape.CutCornerShape(6.dp),
                    border = BorderStroke(1.dp, EsperColors.Cyan.copy(alpha = 0.6f)),
                ) {
                Box(Modifier.padding(5.dp).size(18.dp), contentAlignment = Alignment.Center) {
                    EsperIcon(EsperGlyph.CHECK, "Watched", Modifier.fillMaxSize(), EsperColors.Cyan)
                }
                }
            }
            if (menu != null) {
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    shape = EsperHudShape,
                    containerColor = EsperGlass.Menu,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, EsperGlass.Edge),
                ) {
                    menu { menuOpen = false }
                }
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = EsperColors.Text,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = EsperColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HeroBanner(
    artwork: ArtworkRequest,
    eyebrow: String,
    title: String,
    description: String,
    onPlay: (() -> Unit)?,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bannerHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.55f)
        .coerceIn(250.dp, 430.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .clip(EsperHudShape)
            .background(EsperColors.BackgroundElevated)
            .border(1.dp, EsperGlass.Edge, EsperHudShape),
    ) {
        ArtworkImage(
            request = artwork,
            contentDescription = "$title backdrop",
            showFallbackTitle = false,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.04f),
                        0.38f to EsperColors.Background.copy(alpha = 0.36f),
                        1f to EsperColors.Background.copy(alpha = 0.92f),
                    ),
                ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (eyebrow.isNotBlank()) {
                Text(
                    eyebrow.uppercase(),
                    modifier = Modifier
                        .clip(EsperHudShape)
                        .background(EsperColors.Background.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = EsperColors.Cyan,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                color = EsperColors.Text,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = EsperColors.Text.copy(alpha = 0.82f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onPlay != null) {
                    Box(
                        Modifier
                            .width(72.dp)
                            .height(44.dp)
                            .clip(EsperHudShape)
                            .background(EsperGlass.Accent)
                            .clickable(onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        EsperIcon(EsperGlyph.PLAY, "Play", Modifier.size(22.dp), EsperColors.Background)
                    }
                }
                IconAction(EsperGlyph.INFO, "Details", onDetails)
            }
        }
    }
}

@Composable
fun ContentHeading(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .background(Brush.verticalGradient(listOf(EsperColors.Magenta, EsperColors.Cyan))),
            )
            Text(
                title,
                modifier = Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.titleLarge,
                color = EsperColors.Text,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeonPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    warning: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp),
                color = if (warning) Color(0xFFFFC107) else EsperColors.Cyan,
                containerColor = EsperColors.SurfaceHigh,
            )
        },
        content = content,
    )
}

@Composable
fun EmptyCinemaState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .esperGlass(EsperHudShape)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = EsperColors.Text)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = EsperColors.Muted)
        action?.invoke()
    }
}

private fun Modifier.widthPoster(): Modifier = this.then(Modifier.width(142.dp))

@Composable
fun EsperDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = EsperHudShape,
        containerColor = EsperGlass.Menu,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, EsperGlass.Edge),
        content = content,
    )
}

/** Icon button. Long-press shows what it does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconAction(
    glyph: EsperGlyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = EsperColors.Cyan,
    enabled: Boolean = true,
    badge: String? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val color by animateColorAsState(
        if (enabled) tint else EsperColors.Muted,
        tween(150),
        label = "iconTint",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        if (pressed) 0.88f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "actionPress",
    )
    Row(
        modifier
            .heightIn(min = 44.dp)
            .widthIn(min = 44.dp)
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .esperGlass(RoundedCornerShape(50))
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show()
                },
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EsperIcon(glyph, null, Modifier.size(20.dp), color)
        badge?.let {
            Text(it, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}

/** Title with a search icon that expands into a text field. */
@Composable
fun SearchHeader(
    title: String,
    count: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var wantFocus by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val searching = open || query.isNotEmpty()
    BackHandler(enabled = searching) {
        onQueryChange("")
        open = false
    }
    Crossfade(targetState = searching, animationSpec = tween(200), label = "search-header") { showField ->
        if (showField) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(hint) },
                leadingIcon = { EsperIcon(EsperGlyph.SEARCH, null, Modifier.size(20.dp), EsperColors.Cyan) },
                trailingIcon = {
                    IconButton(onClick = { onQueryChange(""); open = false }) {
                        EsperIcon(EsperGlyph.CLOSE, "Close search", Modifier.size(20.dp), EsperColors.Muted)
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = EsperHudShape,
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EsperColors.Cyan,
                    unfocusedBorderColor = EsperColors.Violet.copy(alpha = 0.6f),
                    cursorColor = EsperColors.Magenta,
                ),
            )
            LaunchedEffect(Unit) {
                if (wantFocus) {
                    focus.requestFocus()
                    wantFocus = false
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineMedium, color = EsperColors.Text)
                Text("$count", Modifier.padding(start = 10.dp), color = EsperColors.Muted)
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                IconAction(EsperGlyph.SEARCH, hint, { wantFocus = true; open = true })
            }
        }
    }
}

