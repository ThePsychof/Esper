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
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale

/** Renders textless, per-title tinted fallback art. The title itself is drawn by the UI as an overlay. */
internal object NeonTitleCardRenderer {
    private const val DESIGN_VERSION = "neon-v2"
    private const val HUE_BUCKETS = 12
    private const val TAG = "EsperTitleCards"

    @Volatile
    private var legacyCleaned = false

    private val memoryCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun bucketFor(title: String): Int =
        Math.floorMod(title.trim().lowercase(Locale.ROOT).hashCode(), HUE_BUCKETS)

    private fun hueOf(bucket: Int): Float = bucket * (360f / HUE_BUCKETS)

    fun accentArgb(title: String): Int =
        Color.HSVToColor(floatArrayOf(hueOf(bucketFor(title)), 0.55f, 1f))

    suspend fun loadOrCreate(context: Context, request: ArtworkRequest): Bitmap =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            if (!legacyCleaned) {
                legacyCleaned = true
                File(appContext.filesDir, "artwork/title-cards").deleteRecursively()
            }
            val bucket = bucketFor(request.title)
            val key = "$DESIGN_VERSION-${request.layout.name.lowercase(Locale.ROOT)}-$bucket"
            memoryCache.get(key)?.let { return@withContext it }

            val cacheFile = File(appContext.filesDir, "artwork/title-cards-v2/$key.png")
            if (cacheFile.isFile) {
                BitmapFactory.decodeFile(cacheFile.absolutePath)?.let {
                    memoryCache.put(key, it)
                    return@withContext it
                }
                if (!cacheFile.delete()) {
                    Log.w(TAG, "Could not remove invalid title card cache ${cacheFile.name}")
                }
            }

            val bitmap = render(request.layout, hueOf(bucket))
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

    private fun hsv(hue: Float, saturation: Float, value: Float, alpha: Int = 255): Int =
        Color.HSVToColor(alpha, floatArrayOf(hue % 360f, saturation, value))

    private fun render(layout: TitleCardLayout, hue: Float): Bitmap {
        val portrait = layout == TitleCardLayout.PORTRAIT
        val width = if (portrait) 480 else 960
        val height = if (portrait) 720 else 540
        val w = width.toFloat()
        val h = height.toFloat()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Tinted base gradient.
        canvas.drawRect(
            0f, 0f, w, h,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(hsv(hue, 0.80f, 0.20f), hsv(hue, 0.75f, 0.10f), hsv(hue + 20f, 0.70f, 0.05f)),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        // Main glow and a secondary glow with a shifted hue.
        canvas.drawRect(
            0f, 0f, w, h,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.30f, h * 0.32f, w * 0.95f,
                    intArrayOf(hsv(hue, 0.90f, 1f, 80), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.drawRect(
            0f, 0f, w, h,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.95f, h * 0.92f, w * 0.75f,
                    intArrayOf(hsv(hue + 50f, 0.80f, 1f, 55), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        // Soft diagonal light rays.
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(10, 255, 255, 255)
            strokeWidth = maxOf(w, h) * 0.006f
        }
        canvas.save()
        canvas.rotate(-18f, w / 2f, h / 2f)
        for (i in -8..8) {
            val x = w / 2f + i * w * 0.085f
            canvas.drawLine(x, -h, x, h * 2f, rayPaint)
        }
        canvas.restore()

        // Faint aperture rings, behind where the title overlay sits.
        val ringBase = minOf(w, h)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = ringBase * 0.008f
        }
        ringPaint.color = hsv(hue, 0.55f, 1f, 46)
        canvas.drawCircle(w / 2f, h / 2f, ringBase * 0.34f, ringPaint)
        ringPaint.color = hsv(hue, 0.55f, 1f, 26)
        canvas.drawCircle(w / 2f, h / 2f, ringBase * 0.24f, ringPaint)

        // Vignette keeps the overlay text readable.
        canvas.drawRect(
            0f, 0f, w, h,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, maxOf(w, h) * 0.75f,
                    intArrayOf(Color.TRANSPARENT, Color.argb(170, 0, 0, 0)),
                    floatArrayOf(0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        return bitmap
    }
}