package com.thepsychof.esper.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.thepsychof.esper.data.PlayerSettings
import com.thepsychof.esper.ui.components.EsperGlyph
import com.thepsychof.esper.ui.components.EsperIcon
import com.thepsychof.esper.ui.theme.EsperColors
import com.thepsychof.esper.ui.theme.EsperGlass
import com.thepsychof.esper.ui.theme.esperGlass
import androidx.compose.ui.graphics.SolidColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ───────────────────────── Panel shell ─────────────────────────

/** Right-docked panel in landscape, bottom sheet in portrait. Every secondary player UI uses this. */
@Composable
internal fun PlayerPanel(
    onDismiss: () -> Unit,
    activity: Activity?,
    title: String? = null,
    subtitle: String? = null,
    titleContent: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ApplyPlayerDialogSystemBars(true, activity)
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val landscape = maxWidth > maxHeight
            val panelModifier = if (landscape) {
                Modifier.padding(10.dp).width(minOf(400.dp, maxWidth * 0.5f)).fillMaxHeight()
            } else {
                Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight * 0.86f)
            }
            val shape = if (landscape) {
                RoundedCornerShape(24.dp)
            } else {
                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            }
            AnimatedVisibility(
                visible = shown,
                enter = if (landscape) {
                    slideInHorizontally(tween(240)) { it / 2 } + fadeIn(tween(180))
                } else {
                    slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(180))
                },
                exit = ExitTransition.None,
                modifier = Modifier.align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter),
            ) {
                Surface(
                    modifier = panelModifier
                        .clip(shape)
                        .background(EsperGlass.PanelFill)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    color = Color.Transparent,
                    contentColor = EsperColors.Text,
                    shape = shape,
                    border = BorderStroke(1.dp, EsperGlass.Edge),
                ) {
                    Column {
                        if (!landscape) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = 10.dp)
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(EsperColors.Text.copy(alpha = 0.22f)),
                            )
                        }
                        PanelHeader(title, subtitle, titleContent, onDismiss)
                        val body = Modifier.weight(1f, fill = false).fillMaxWidth()
                        if (scrollable) {
                            Column(
                                body.verticalScroll(rememberScrollState())
                                    .padding(horizontal = 18.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                content = content,
                            )
                        } else {
                            Column(
                                body.padding(horizontal = 18.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                content = content,
                            )
                        }
                        footer?.invoke()
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(
    title: String?,
    subtitle: String?,
    titleContent: (@Composable () -> Unit)?,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)) {
                if (titleContent != null) titleContent() else Text(title ?: "", color = EsperColors.Text)
            }
            subtitle?.let {
                Text(
                    it,
                    color = EsperColors.Muted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose)
                .semantics { contentDescription = "Close" },
            contentAlignment = Alignment.Center,
        ) {
            EsperIcon(EsperGlyph.CLOSE, null, Modifier.size(20.dp), EsperColors.Muted)
        }
    }
}

/** Drop-in replacement for AlertDialog so legacy dialogs share the panel look. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = EsperColors.Surface,
    titleContentColor: Color = EsperColors.Text,
    textContentColor: Color = EsperColors.Text,
) {
    PlayerPanel(
        onDismiss = onDismissRequest,
        activity = null,
        titleContent = title,
        scrollable = false,
        footer = {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.Center,
            ) {
                dismissButton?.invoke()
                confirmButton()
            }
        },
    ) {
        text?.invoke()
    }
}

// ───────────────────────── Shared primitives ─────────────────────────

@Composable
internal fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .esperGlass(RoundedCornerShape(18.dp), EsperColors.SurfaceHigh)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun PillChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) EsperColors.Cyan else EsperColors.Text.copy(alpha = 0.08f))
            .border(
                1.dp,
                if (selected) Color.Transparent else EsperGlass.Hairline,
                RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) EsperColors.Background else EsperColors.Text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun PanelButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (accent) EsperColors.Cyan else EsperColors.Text.copy(alpha = 0.08f))
            .border(
                1.dp,
                if (accent) Color.Transparent else EsperGlass.Hairline,
                RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (accent) EsperColors.Background else EsperColors.Text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RoundStepButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(EsperColors.Text.copy(alpha = 0.1f))
            .border(1.dp, EsperGlass.Hairline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = EsperColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun SegmentedTabs(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .esperGlass(RoundedCornerShape(14.dp), EsperColors.SurfaceHigh)
            .padding(4.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (selected) EsperColors.Cyan else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) EsperColors.Background else EsperColors.Muted,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
internal fun PanelSlider(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true,
    onFinished: (() -> Unit)? = null,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = EsperColors.Muted, style = MaterialTheme.typography.labelMedium)
            Text(
                valueText,
                color = EsperColors.Text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            onValueChangeFinished = onFinished,
            colors = playerSliderColors(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> SettingsChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (value, label) ->
                PillChoice(label, selected == value) { onSelect(value) }
            }
        }
    }
}

@Composable
internal fun SettingsToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp), color = EsperColors.Text)
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EsperColors.Background,
                checkedTrackColor = EsperColors.Cyan,
                uncheckedThumbColor = EsperColors.Muted,
                uncheckedTrackColor = EsperColors.SurfaceHigh,
                uncheckedBorderColor = EsperColors.Muted.copy(alpha = 0.5f),
            ),
        )
    }
}

@Composable
internal fun SettingsSection(title: String) {
    Text(
        title.uppercase(),
        color = EsperColors.Cyan,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.2.sp,
    )
}

@Composable
internal fun InfoLine(line: String) {
    val label = line.substringBefore(": ", "")
    val value = line.substringAfter(": ", line)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (label.isNotEmpty() && label != line) {
            Text(label, color = EsperColors.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.4f))
            Text(value, color = EsperColors.Text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.6f))
        } else {
            Text(line, color = EsperColors.Text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Top-bar audio-track button. Uses a music note so it no longer looks like the volume control. */
@Composable
internal fun PlayerAudioButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Audio tracks" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            val w = size.width
            val h = size.height
            val sw = (size.minDimension * 0.085f).coerceAtLeast(1.6f)
            drawCircle(EsperColors.Text, radius = w * 0.15f, center = Offset(w * 0.36f, h * 0.74f))
            drawLine(EsperColors.Text, Offset(w * 0.51f, h * 0.74f), Offset(w * 0.51f, h * 0.2f), sw, StrokeCap.Round)
            drawLine(EsperColors.Text, Offset(w * 0.51f, h * 0.2f), Offset(w * 0.8f, h * 0.36f), sw, StrokeCap.Round)
        }
    }
}

internal fun speedText(value: Float): String =
    if (value == value.roundToInt().toFloat()) value.roundToInt().toString()
    else "%.2f".format(Locale.US, value).trimEnd('0')

private fun delayText(ms: Int): String =
    if (ms == 0) "0.00 s" else "%+.2f s".format(Locale.US, ms / 1000f)

// ───────────────────────── Speed ─────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SpeedPanel(
    speed: Float,
    activity: Activity?,
    onChange: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableFloatStateOf(speed) }
    fun snap(v: Float) = (v.coerceIn(0.25f, 4f) * 20f).roundToInt() / 20f
    fun set(v: Float, commit: Boolean) {
        val s = snap(v)
        value = s
        onChange(s)
        if (commit) onCommit(s)
    }
    PlayerPanel(
        title = "Playback speed",
        subtitle = "Drag the dial, or pick a preset",
        activity = activity,
        onDismiss = onDismiss,
    ) {
        PanelCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(speedText(value), color = EsperColors.Cyan, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                Text(
                    "×",
                    color = EsperColors.Muted,
                    fontSize = 24.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
            SpeedDial(
                value = value,
                onValueChange = { set(it, false) },
                onFinished = { onCommit(value) },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelButton("−0.05", { set(value - 0.05f, true) }, Modifier.weight(1f))
                PanelButton("Normal 1×", { set(1f, true) }, Modifier.weight(1.4f), accent = value != 1f)
                PanelButton("+0.05", { set(value + 0.05f, true) }, Modifier.weight(1f))
            }
        }
        SettingsSection("Presets")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            playbackSpeeds.forEach { preset ->
                PillChoice("${speedText(preset)}×", value == preset) { set(preset, true) }
            }
        }
    }
}

@Composable
private fun SpeedDial(value: Float, onValueChange: (Float) -> Unit, onFinished: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val currentValue by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onFinished)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) {
                val spacing = 10.dp.toPx()
                var start = 1f
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = currentValue; total = 0f },
                    onDragEnd = { finished() },
                    onDragCancel = { finished() },
                    onHorizontalDrag = { pointer, dx ->
                        pointer.consume()
                        total += dx
                        val next = ((start - total / spacing * 0.05f).coerceIn(0.25f, 4f) * 20f).roundToInt() / 20f
                        if (next != currentValue) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            change(next)
                        }
                    },
                )
            },
    ) {
        val spacing = 10.dp.toPx()
        val cx = size.width / 2f
        for (i in 5..80) {
            val v = i * 0.05f
            val x = cx + (v - value) / 0.05f * spacing
            if (x < -spacing || x > size.width + spacing) continue
            val whole = i % 20 == 0
            val major = i % 5 == 0
            val tick = size.height * when {
                whole -> 0.55f
                major -> 0.38f
                else -> 0.22f
            }
            val fade = (1f - abs(x - cx) / cx).coerceIn(0.15f, 1f)
            drawLine(
                EsperColors.Text.copy(alpha = fade * 0.8f),
                Offset(x, size.height / 2f - tick / 2f),
                Offset(x, size.height / 2f + tick / 2f),
                strokeWidth = if (whole) 2.dp.toPx() else 1.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawLine(
            EsperColors.Cyan,
            Offset(cx, 6.dp.toPx()),
            Offset(cx, size.height - 6.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

// ───────────────────────── Sleep timer ─────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepPanel(
    remainingMs: Long?,
    activity: Activity?,
    onSet: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var custom by remember { mutableIntStateOf(20) }
    PlayerPanel(
        title = "Sleep timer",
        subtitle = "Stop playback automatically",
        activity = activity,
        onDismiss = onDismiss,
    ) {
        if (remainingMs != null) {
            PanelCard {
                Text(
                    "Stopping in about ${remainingMs / 60_000 + 1} min",
                    color = EsperColors.Cyan,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                PanelButton("Turn off timer", { onSet(null); onDismiss() }, Modifier.fillMaxWidth())
            }
        }
        SettingsSection("Quick start")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(15, 30, 45, 60, 90).forEach { minutes ->
                PillChoice("$minutes min", false) { onSet(minutes); onDismiss() }
            }
        }
        SettingsSection("Custom")
        PanelCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundStepButton("−") { custom = (custom - 5).coerceAtLeast(5) }
                Text("$custom min", color = EsperColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                RoundStepButton("+") { custom = (custom + 5).coerceAtMost(240) }
            }
            PanelButton(
                "Start $custom min timer",
                { onSet(custom); onDismiss() },
                Modifier.fillMaxWidth(),
                accent = true,
            )
        }
    }
}

// ───────────────────────── Frame (fit + zoom + position) ─────────────────────────

@Composable
internal fun FramePanel(
    activity: Activity?,
    fitMode: ScreenFitMode,
    onFitMode: (ScreenFitMode) -> Unit,
    zoom: Float,
    horizontal: Float,
    vertical: Float,
    onZoom: (Float) -> Unit,
    onPosition: (Float, Float) -> Unit,
    onCommit: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerPanel(
        title = "Frame",
        subtitle = "Size and position of the picture",
        activity = activity,
        onDismiss = onDismiss,
    ) {
        SegmentedTabs(
            options = ScreenFitMode.entries.map { it.label },
            selectedIndex = fitMode.ordinal,
            onSelect = { onFitMode(ScreenFitMode.entries[it]) },
        )
        Text(
            when (fitMode) {
                ScreenFitMode.FIT -> "Whole picture, with bars if the shapes differ."
                ScreenFitMode.FILL -> "Crops the edges so the screen is full."
                ScreenFitMode.ZOOM -> "Fill, plus a little closer."
            },
            color = EsperColors.Muted,
            style = MaterialTheme.typography.bodySmall,
        )
        FramePad(zoom, horizontal, vertical, onPosition, onCommit)
        PanelCard {
            PanelSlider(
                label = "Extra zoom",
                valueText = "${(zoom * 100f).roundToInt()}%",
                value = zoom,
                onChange = onZoom,
                range = 0.5f..3f,
                onFinished = onCommit,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "X ${(horizontal * 100).roundToInt()}% · Y ${(vertical * 100).roundToInt()}%",
                    color = EsperColors.Muted,
                    style = MaterialTheme.typography.labelMedium,
                )
                PanelButton("Reset", onReset)
            }
        }
        Text(
            "You can also pinch on the video to zoom.",
            color = EsperColors.Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun FramePad(
    zoom: Float,
    h: Float,
    v: Float,
    onPosition: (Float, Float) -> Unit,
    onCommit: () -> Unit,
) {
    val hNow by rememberUpdatedState(h)
    val vNow by rememberUpdatedState(v)
    val positionNow by rememberUpdatedState(onPosition)
    val commitNow by rememberUpdatedState(onCommit)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
            .border(1.dp, EsperGlass.Hairline, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { commitNow() },
                    onDragCancel = { commitNow() },
                    onDrag = { pointer, drag ->
                        pointer.consume()
                        positionNow(
                            (hNow + drag.x / (size.width / 2f)).coerceIn(-1f, 1f),
                            (vNow + drag.y / (size.height / 2f)).coerceIn(-1f, 1f),
                        )
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val guide = EsperGlass.Hairline
            drawLine(guide, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.dp.toPx())
            drawLine(guide, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
            val z = zoom.coerceIn(0.5f, 3f)
            val fw = size.width * 0.56f * z
            val fh = size.height * 0.56f * z
            val cx = size.width / 2f + h * size.width * 0.3f
            val cy = size.height / 2f + v * size.height * 0.3f
            val topLeft = Offset(cx - fw / 2f, cy - fh / 2f)
            val corner = CornerRadius(10.dp.toPx())
            drawRoundRect(EsperColors.Cyan.copy(alpha = 0.16f), topLeft, Size(fw, fh), corner)
            drawRoundRect(EsperColors.Cyan, topLeft, Size(fw, fh), corner, style = Stroke(2.dp.toPx()))
            drawCircle(EsperColors.Cyan, 4.dp.toPx(), Offset(cx, cy))
        }
        Text(
            "Drag to reposition",
            color = EsperColors.Muted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
        )
    }
}

// ───────────────────────── Tools ─────────────────────────

/** Which side of the player controls brightness and volume. */
internal object GestureSides {
    private val state = androidx.compose.runtime.mutableStateOf(false)
    val swapped: Boolean get() = state.value

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences("player_gestures", android.content.Context.MODE_PRIVATE)

    fun load(context: android.content.Context): Boolean {
        state.value = prefs(context).getBoolean("swapped", false)
        return true
    }

    fun toggle(context: android.content.Context) {
        state.value = !state.value
        prefs(context).edit().putBoolean("swapped", state.value).apply()
    }
}

private class ToolEntry(
    val title: String,
    val state: String,
    val active: Boolean,
    val onClick: () -> Unit,
    val icon: @Composable (Color) -> Unit,
)

@Composable
internal fun ToolsPanel(
    activity: Activity?,
    fitLabel: String,
    loopLabel: String,
    sleepRemainingMs: Long?,
    canMarkWatched: Boolean,
    watched: Boolean,
    onFrame: () -> Unit,
    onLoop: () -> Unit,
    onSleep: () -> Unit,
    onInfo: () -> Unit,
    onSettings: () -> Unit,
    onToggleWatched: () -> Unit,
    onDismiss: () -> Unit,
    volumeBoost: Boolean,
    onToggleVolumeBoost: () -> Unit,
) {
    val loopSet = !loopLabel.contains("set start")
    val gestureContext = androidx.compose.ui.platform.LocalContext.current
    val entries = buildList {
        add(
            ToolEntry("Frame", "$fitLabel · size & position", false, onFrame) { tint ->
                EsperIcon(EsperGlyph.EXPAND, null, Modifier.size(20.dp), tint)
            },
        )
        add(
            ToolEntry("A-B repeat", loopLabel.substringAfter("A-B repeat · "), loopSet, onLoop) { tint ->
                EsperIcon(EsperGlyph.REFRESH, null, Modifier.size(20.dp), tint)
            },
        )
        add(
            ToolEntry(
                "Sleep timer",
                if (sleepRemainingMs == null) "Off" else "${sleepRemainingMs / 60_000 + 1} min left",
                sleepRemainingMs != null,
                onSleep,
            ) { tint -> Text("zZ", color = tint, fontWeight = FontWeight.Bold, fontSize = 14.sp) },
        )
        add(
            ToolEntry(
                "Volume boost",
                if (volumeBoost) "On · up to 200%" else "Off",
                volumeBoost,
                onToggleVolumeBoost,
            ) { tint -> EsperIcon(EsperGlyph.VOLUME, null, Modifier.size(20.dp), tint) },
        )
        add(
            ToolEntry(
                "Swap gestures",
                if (GestureSides.swapped) "Volume left · brightness right" else "Brightness left · volume right",
                GestureSides.swapped,
                { GestureSides.toggle(gestureContext) },
            ) { tint -> Text("⇄", color = tint, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        )
        add(
            ToolEntry("Info", "Details about this file", false, onInfo) { tint ->
                EsperIcon(EsperGlyph.INFO, null, Modifier.size(20.dp), tint)
            },
        )
        add(
            ToolEntry("Settings", "Gestures, controls, episodes", false, onSettings) { tint ->
                EsperIcon(EsperGlyph.SETTINGS, null, Modifier.size(20.dp), tint)
            },
        )
        if (canMarkWatched) {
            add(
                ToolEntry(
                    if (watched) "Mark unwatched" else "Mark watched",
                    if (watched) "Currently watched" else "Not marked yet",
                    watched,
                    onToggleWatched,
                ) { tint -> EsperIcon(EsperGlyph.DONE_ALL, null, Modifier.size(20.dp), tint) },
            )
        }
    }
    PlayerPanel(title = "Tools", subtitle = "Everything else for this video", activity = activity, onDismiss = onDismiss) {
        entries.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { ToolTile(it, Modifier.weight(1f).fillMaxHeight()) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ToolTile(entry: ToolEntry, modifier: Modifier) {
    val tint = if (entry.active) EsperColors.Cyan else EsperColors.Text
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (entry.active) EsperColors.Cyan.copy(alpha = 0.14f) else EsperColors.SurfaceHigh.copy(alpha = 0.6f))
            .border(
                1.dp,
                if (entry.active) SolidColor(EsperColors.Cyan.copy(alpha = 0.5f)) else EsperGlass.Edge,
                shape,
            )
            .clickable(onClick = entry.onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { entry.icon(tint) }
        Column {
            Text(
                entry.title,
                color = EsperColors.Text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                entry.state,
                color = EsperColors.Muted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ───────────────────────── Audio + subtitles ─────────────────────────

@Composable
internal fun <T> TracksPanel(
    audio: Boolean,
    activity: Activity?,
    tracks: List<T>,
    label: (T) -> String,
    details: (T) -> String?,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    subtitlesOff: Boolean,
    onSubtitlesOff: () -> Unit,
    onAddFile: () -> Unit,
    onFindOnline: () -> Unit,
    errorText: String?,
    delayMs: Int,
    delaySupported: Boolean,
    onDelayChange: (Int) -> Unit,
    onDelayCommit: () -> Unit,
    onDelaySet: (Int) -> Unit,
    settings: PlayerSettings,
    onUpdateSettings: ((PlayerSettings) -> PlayerSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    PlayerPanel(
        title = if (audio) "Audio" else "Subtitles",
        subtitle = if (audio) "Choose a soundtrack" else "Tracks, timing and style",
        activity = activity,
        onDismiss = onDismiss,
    ) {
        if (!audio) SegmentedTabs(listOf("Tracks", "Timing", "Style"), tab) { tab = it }
        if (audio || tab == 0) {
            if (!audio) {
                TrackChoice("Subtitles off", subtitlesOff, onSubtitlesOff)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PanelButton("From file", onAddFile, Modifier.weight(1f))
                    PanelButton("Find online", onFindOnline, Modifier.weight(1f))
                }
                errorText?.let {
                    Text(it, color = EsperColors.Error, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (tracks.isEmpty()) {
                Text(
                    if (audio) "No selectable audio tracks are available."
                    else "No embedded subtitle tracks. Add a file or search online.",
                    color = EsperColors.Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            tracks.forEach { track ->
                TrackChoice(label(track), isSelected(track), { onSelect(track) }, details(track))
            }
        } else if (tab == 1) {
            PanelCard {
                Text(
                    delayText(delayMs),
                    color = EsperColors.Cyan,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PanelButton("−250 ms", { onDelaySet(delayMs - 250) }, Modifier.weight(1f), enabled = delaySupported)
                    PanelButton("Reset", { onDelaySet(0) }, Modifier.weight(1f), enabled = delaySupported)
                    PanelButton("+250 ms", { onDelaySet(delayMs + 250) }, Modifier.weight(1f), enabled = delaySupported)
                }
                PanelSlider(
                    label = "Fine tune",
                    valueText = "$delayMs ms",
                    value = delayMs.toFloat(),
                    onChange = { onDelayChange((it / 250f).roundToInt() * 250) },
                    range = -10_000f..10_000f,
                    steps = 79,
                    enabled = delaySupported,
                    onFinished = onDelayCommit,
                )
            }
            Text(
                if (delaySupported) {
                    "Timing is saved per title for external SRT and WebVTT tracks."
                } else {
                    "Timing is available once an external SRT or WebVTT track is selected."
                },
                color = EsperColors.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            SubtitlePreview(settings)
            SubtitleStyleContent(settings, onUpdateSettings)
        }
    }
}

@Composable
private fun SubtitlePreview(settings: PlayerSettings) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2A3350), Color(0xFF0B0E18)))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val fontSize = (settings.subtitleFontSizeSp * 0.75f).coerceIn(11f, 30f).sp
        val outlinePx = with(LocalDensity.current) { settings.subtitleOutlineWidthDp.dp.toPx() }
        Surface(
            modifier = Modifier.padding(bottom = 10.dp),
            color = subtitleBackgroundColor(settings.subtitleBackgroundColor)
                .copy(alpha = settings.subtitleBackgroundOpacity),
            shape = RoundedCornerShape(6.dp),
        ) {
            Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                if (outlinePx > 0f) {
                    Text(
                        "Subtitles look like this",
                        color = subtitleColor(settings.subtitleOutlineColor),
                        fontSize = fontSize,
                        fontFamily = subtitleFontFamily(settings.subtitleFontFamily),
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(drawStyle = Stroke(width = outlinePx)),
                    )
                }
                Text(
                    "Subtitles look like this",
                    color = subtitleColor(settings.subtitleTextColor),
                    fontSize = fontSize,
                    fontFamily = subtitleFontFamily(settings.subtitleFontFamily),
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
private fun SwatchRow(
    label: String,
    options: List<Pair<String, Color>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { (key, color) ->
                val isSelected = key == selected
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            if (isSelected) 3.dp else 1.dp,
                            if (isSelected) EsperColors.Cyan else EsperColors.Text.copy(alpha = 0.25f),
                            CircleShape,
                        )
                        .clickable { onSelect(key) }
                        .semantics { contentDescription = key },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShadeSwatchRow(
    label: String,
    colors: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var openColor by remember { mutableStateOf<String?>(null) }
    val lift = with(LocalDensity.current) { 44.dp.roundToPx() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = EsperColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            colors.forEach { base ->
                val isSelected = selected.substringBefore('_') == base
                val shown = if (isSelected) selected else base
                Box {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(subtitleColor(shown))
                            .border(
                                if (isSelected) 3.dp else 1.dp,
                                if (isSelected) EsperColors.Cyan else EsperColors.Text.copy(alpha = 0.25f),
                                CircleShape,
                            )
                            .combinedClickable(
                                onClick = { onSelect(shown) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    openColor = base
                                },
                            )
                            .semantics { contentDescription = shown },
                    )
                    if (openColor == base) {
                        Popup(
                            alignment = Alignment.BottomCenter,
                            offset = IntOffset(0, -lift),
                            onDismissRequest = { openColor = null },
                        ) {
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(EsperColors.SurfaceHigh)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("", "_soft", "_dim").forEach { shade ->
                                    val key = base + shade
                                    Box(
                                        Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(subtitleColor(key))
                                            .border(
                                                if (key == selected) 3.dp else 1.dp,
                                                if (key == selected) EsperColors.Cyan
                                                else EsperColors.Text.copy(alpha = 0.25f),
                                                CircleShape,
                                            )
                                            .clickable {
                                                onSelect(key)
                                                openColor = null
                                            }
                                            .semantics { contentDescription = key },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SubtitleStyleContent(
    settings: PlayerSettings,
    onUpdate: ((PlayerSettings) -> PlayerSettings) -> Unit,
) {
    PanelCard {
        SettingsSection("Text")
        PanelSlider(
            label = "Size",
            valueText = "${settings.subtitleFontSizeSp.roundToInt()} sp",
            value = settings.subtitleFontSizeSp,
            onChange = { size -> onUpdate { it.copy(subtitleFontSizeSp = size) } },
            range = 14f..42f,
        )
        SettingsChoiceRow(
            "Font",
            listOf("default" to "Default", "sans_serif" to "Sans", "serif" to "Serif", "monospace" to "Mono"),
            settings.subtitleFontFamily,
        ) { family -> onUpdate { it.copy(subtitleFontFamily = family) } }
        ShadeSwatchRow(
            "Color (hold for shades)",
            listOf("white", "yellow", "cyan", "red", "green"),
            settings.subtitleTextColor,
        ) { color -> onUpdate { it.copy(subtitleTextColor = color) } }
    }
    PanelCard {
        SettingsSection("Background")
        SwatchRow(
            "Color",
            listOf("black", "charcoal", "navy", "purple").map { it to subtitleBackgroundColor(it) },
            settings.subtitleBackgroundColor,
        ) { color -> onUpdate { it.copy(subtitleBackgroundColor = color) } }
        PanelSlider(
            label = "Opacity",
            valueText = "${(settings.subtitleBackgroundOpacity * 100).roundToInt()}%",
            value = settings.subtitleBackgroundOpacity,
            onChange = { value -> onUpdate { it.copy(subtitleBackgroundOpacity = value) } },
            range = 0f..1f,
        )
    }
    PanelCard {
        SettingsSection("Outline and shadow")
        PanelSlider(
            label = "Outline width",
            valueText = "${settings.subtitleOutlineWidthDp.roundToInt()} dp",
            value = settings.subtitleOutlineWidthDp,
            onChange = { width -> onUpdate { it.copy(subtitleOutlineWidthDp = width) } },
            range = 0f..4f,
        )
        SwatchRow(
            "Outline color",
            listOf("black", "white", "yellow").map { it to subtitleColor(it) },
            settings.subtitleOutlineColor,
        ) { color -> onUpdate { it.copy(subtitleOutlineColor = color) } }
        SettingsToggleRow("Text shadow", settings.subtitleShadowEnabled) { enabled ->
            onUpdate { it.copy(subtitleShadowEnabled = enabled) }
        }
    }
    PanelCard {
        SettingsSection("Position and default")
        PanelSlider(
            label = "Height above the bottom edge",
            valueText = "${(settings.subtitleVerticalPosition * 100).roundToInt()}%",
            value = settings.subtitleVerticalPosition,
            onChange = { value -> onUpdate { it.copy(subtitleVerticalPosition = value) } },
            range = 0.05f..0.45f,
        )
        SettingsToggleRow("Turn subtitles on by default", settings.subtitlesEnabledByDefault) { enabled ->
            onUpdate { it.copy(subtitlesEnabledByDefault = enabled) }
        }
    }
}