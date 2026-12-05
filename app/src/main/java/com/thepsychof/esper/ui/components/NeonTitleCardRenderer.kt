package com.thepsychof.esper.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Log
import android.util.LruCache
import com.thepsychof.esper.ui.theme.EsperColors
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal object NeonTitleCardRenderer {
    private const val DESIGN_VERSION = "neon-title-v1"
    private const val TAG = "EsperTitleCards"

    private val memoryCache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun loadOrCreate(context: Context, request: ArtworkRequest): Bitmap =
        withContext(Dispatchers.IO) {
            val key = cacheKey(request)
            memoryCache.get(key)?.let { return@withContext it }

            val cacheFile = File(context.applicationContext.filesDir, "artwork/title-cards/$key.png")
            if (cacheFile.isFile) {
                BitmapFactory.decodeFile(cacheFile.absolutePath)?.let {
                    memoryCache.put(key, it)
                    return@withContext it
                }
                if (!cacheFile.delete()) {
                    Log.w(TAG, "Could not remove invalid title card cache ${cacheFile.name}")
                }
            }

            val bitmap = render(request)
            try {
                val directory = cacheFile.parentFile
                if (directory == null || (!directory.isDirectory && !directory.mkdirs())) {
                    throw IOException("Could not create title card cache directory")
                }
                cacheFile.outputStream().use { output ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        throw IOException("Could not encode title card")
                    }
                }
            } catch (error: IOException) {
                Log.w(TAG, "Could not persist generated title card", error)
            }
            memoryCache.put(key, bitmap)
            bitmap
        }

    private fun render(request: ArtworkRequest): Bitmap {
        val width = if (request.layout == TitleCardLayout.PORTRAIT) 720 else 1280
        val height = if (request.layout == TitleCardLayout.PORTRAIT) 1080 else 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawBackground(canvas, width, height)
        drawTitle(canvas, request, width, height)
        return bitmap
    }

    private fun drawBackground(canvas: Canvas, width: Int, height: Int) {
        val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                intArrayOf(
                    Color.rgb(8, 9, 15),
                    Color.rgb(16, 19, 33),
                    Color.rgb(10, 13, 23),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), base)

        val cyanGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.38f,
                height * 0.42f,
                width * 0.84f,
                intArrayOf(Color.argb(34, 0, 229, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), cyanGlow)

        val violetGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.94f,
                height * 0.82f,
                width * 0.58f,
                intArrayOf(Color.argb(22, 139, 92, 246), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), violetGlow)
    }

    private fun drawTitle(canvas: Canvas, request: ArtworkRequest, width: Int, height: Int) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = EsperColors.Text.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.025f
            setShadowLayer(14f, 0f, 0f, Color.argb(50, 0, 229, 255))
        }
        val maxTextWidth = width * 0.78f
        var textSize = if (request.layout == TitleCardLayout.PORTRAIT) width * 0.078f else width * 0.054f
        val maxLines = if (request.layout == TitleCardLayout.PORTRAIT) 6 else 5
        var lines: List<String>
        do {
            titlePaint.textSize = textSize
            lines = wrapTitle(request.title.trim(), titlePaint, maxTextWidth)
            if (lines.size <= maxLines || textSize <= 28f) break
            textSize -= 2f
        } while (true)

        val metrics = titlePaint.fontMetrics
        val lineHeight = (metrics.descent - metrics.ascent) * 1.18f
        val episodeText = request.episodeNumber?.let { "EP ${it.toString().padStart(2, '0')}" }
        val episodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = EsperColors.Cyan.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textSize = width * 0.035f
            letterSpacing = 0.16f
        }
        val episodeHeight = if (episodeText == null) 0f else {
            episodePaint.fontMetrics.descent - episodePaint.fontMetrics.ascent + width * 0.035f
        }
        val titleHeight = lines.size * lineHeight
        val totalHeight = titleHeight + episodeHeight
        val titleTop = (height - totalHeight) / 2f
        val firstBaseline = titleTop - metrics.ascent

        lines.forEachIndexed { index, line ->
            canvas.drawText(line, width / 2f, firstBaseline + index * lineHeight, titlePaint)
        }
        if (episodeText != null) {
            val episodeMetrics = episodePaint.fontMetrics
            val episodeBaseline = titleTop + titleHeight + width * 0.035f - episodeMetrics.ascent
            canvas.drawText(episodeText, width / 2f, episodeBaseline, episodePaint)
        }
    }

    private fun wrapTitle(title: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var currentLine = ""
        title.split(Regex("\\s+")).filter(String::isNotBlank).forEach { word ->
            val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (paint.measureText(candidate) <= maxWidth) {
                currentLine = candidate
            } else {
                if (currentLine.isNotEmpty()) {
                    lines += currentLine
                    currentLine = ""
                }
                if (paint.measureText(word) <= maxWidth) {
                    currentLine = word
                } else {
                    var segment = ""
                    word.forEach { character ->
                        if (segment.isNotEmpty() && paint.measureText(segment + character) > maxWidth) {
                            lines += segment
                            segment = character.toString()
                        } else {
                            segment += character
                        }
                    }
                    currentLine = segment
                }
            }
        }
        if (currentLine.isNotEmpty()) lines += currentLine
        return lines.ifEmpty { listOf(title) }
    }

    private fun cacheKey(request: ArtworkRequest): String {
        val value = "$DESIGN_VERSION\u0000${request.layout}\u0000${request.title.trim()}\u0000${request.episodeNumber ?: ""}\u0000${request.mediaFileId ?: ""}"
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }
}
