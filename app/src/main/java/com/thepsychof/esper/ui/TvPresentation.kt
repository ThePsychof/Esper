package com.thepsychof.esper.ui

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.media3.common.text.Cue
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.thepsychof.esper.data.PlayerSettings

/** Full-screen video + styled subtitles shown on the connected TV (second display). */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TvPresentation private constructor(outer: Context, display: Display) :
    Presentation(outer, display) {

    lateinit var surfaceView: SurfaceView
        private set
    private lateinit var frame: AspectRatioFrameLayout
    private lateinit var subtitleView: SubtitleView
    private lateinit var externalText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ctx = context
        val match = FrameLayout.LayoutParams.MATCH_PARENT
        val wrap = FrameLayout.LayoutParams.WRAP_CONTENT

        surfaceView = SurfaceView(ctx)
        frame = AspectRatioFrameLayout(ctx).apply {
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            addView(surfaceView, FrameLayout.LayoutParams(match, match))
        }
        subtitleView = SubtitleView(ctx)
        externalText = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
            maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.9f).toInt()
        }

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.BLACK)
            addView(frame, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
            addView(subtitleView, FrameLayout.LayoutParams(match, match))
            addView(
                externalText,
                FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL),
            )
        }
        setContentView(root)
    }

    fun setAspect(ratio: Float) {
        if (ratio > 0f && ::frame.isInitialized) frame.setAspectRatio(ratio)
    }

    fun setCues(cues: List<Cue>) {
        if (::subtitleView.isInitialized) subtitleView.setCues(cues)
    }

    fun setExternalText(text: String?) {
        if (!::externalText.isInitialized) return
        externalText.text = text.orEmpty()
        externalText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun applySettings(s: PlayerSettings) {
        if (!::subtitleView.isInitialized) return
        val textColor = textColor(s.subtitleTextColor)
        val base = backgroundColor(s.subtitleBackgroundColor)
        val bg = Color.argb(
            (s.subtitleBackgroundOpacity.coerceIn(0f, 1f) * 255).toInt(),
            Color.red(base), Color.green(base), Color.blue(base),
        )
        val typeface = when (s.subtitleFontFamily) {
            "serif" -> Typeface.SERIF
            "monospace" -> Typeface.MONOSPACE
            "sans_serif" -> Typeface.SANS_SERIF
            else -> null
        }
        subtitleView.setStyle(
            CaptionStyleCompat(
                textColor,
                bg,
                Color.TRANSPARENT,
                when {
                    s.subtitleOutlineWidthDp > 0f -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                    s.subtitleShadowEnabled -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                    else -> CaptionStyleCompat.EDGE_TYPE_NONE
                },
                outlineColor(s.subtitleOutlineColor),
                typeface,
            ),
        )
        val fraction = s.subtitleFontSizeSp / 23f * SubtitleView.DEFAULT_TEXT_SIZE_FRACTION
        subtitleView.setFractionalTextSize(fraction)
        subtitleView.setBottomPaddingFraction(s.subtitleVerticalPosition)

        val metrics = context.resources.displayMetrics
        externalText.setTextSize(TypedValue.COMPLEX_UNIT_PX, metrics.heightPixels * fraction)
        externalText.setTextColor(textColor)
        externalText.setBackgroundColor(bg)
        externalText.typeface = typeface ?: Typeface.DEFAULT
        val pad = (metrics.heightPixels * 0.012f).toInt()
        externalText.setPadding(pad * 2, pad, pad * 2, pad)
        if (s.subtitleShadowEnabled) {
            externalText.setShadowLayer(6f, 1f, 2f, Color.BLACK)
        } else {
            externalText.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        (externalText.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.bottomMargin = (metrics.heightPixels * s.subtitleVerticalPosition).toInt()
            externalText.layoutParams = it
        }
    }

    private fun textColor(name: String): Int = when (name) {
        "yellow" -> Color.parseColor("#FFE08A")
        "cyan" -> Color.parseColor("#00E5FF")
        "red" -> Color.parseColor("#FF6B6B")
        "green" -> Color.parseColor("#8EE6A0")
        else -> Color.WHITE
    }

    private fun backgroundColor(name: String): Int = when (name) {
        "charcoal" -> Color.parseColor("#303030")
        "navy" -> Color.parseColor("#10243A")
        "purple" -> Color.parseColor("#38223F")
        else -> Color.BLACK
    }

    private fun outlineColor(name: String): Int = when (name) {
        "white" -> Color.WHITE
        "yellow" -> Color.parseColor("#FFE08A")
        else -> Color.BLACK
    }

    companion object {
        fun findDisplay(context: Context): Display? {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            return manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
                ?: manager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        }

        fun create(context: Context): TvPresentation? {
            val display = findDisplay(context) ?: return null
            return try {
                TvPresentation(context, display).also { it.show() }
            } catch (_: RuntimeException) {
                null
            }
        }
    }
}