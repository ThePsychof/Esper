package com.thepsychof.esper.data

import android.content.Context
import java.security.MessageDigest

data class PlayerSettings(
    val defaultSpeed: Float = 1f,
    val doubleTapSeekSeconds: Int = 10,
    val autoHideSeconds: Int = 3,
    val defaultFitMode: String = "fit",
    val videoZoom: Float = 1f,
    val videoHorizontalPosition: Float = 0f,
    val videoVerticalPosition: Float = 0f,
    val brightnessGesturesEnabled: Boolean = true,
    val volumeGesturesEnabled: Boolean = true,
    val subtitleFontSizeSp: Float = 23f,
    val subtitleFontFamily: String = "default",
    val subtitleTextColor: String = "white",
    val subtitleBackgroundColor: String = "black",
    val subtitleBackgroundOpacity: Float = 0.72f,
    val subtitleOutlineWidthDp: Float = 0f,
    val subtitleOutlineColor: String = "black",
    val subtitleShadowEnabled: Boolean = true,
    val subtitleVerticalPosition: Float = 0.14f,
    val subtitlesEnabledByDefault: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val nextEpisodeCountdownSeconds: Int = 8,
    val orientationMode: String = "system",
)

private val subtitleTextColors = listOf("white", "yellow", "cyan", "red", "green")
    .flatMap { listOf(it, "${it}_soft", "${it}_dim") }
    .toSet()

class PlayerSettingsRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "esper_player_settings",
        Context.MODE_PRIVATE,
    )

    fun readSubtitleDelayForTitle(mediaFileId: Long?, mediaUri: String): Int {
        val key = subtitleDelayPreferenceKey(mediaFileId, mediaUri) ?: return 0
        return preferences.getInt(key, 0)
            .coerceIn(-10_000, 10_000)
    }

    fun saveSubtitleDelayForTitle(mediaFileId: Long?, mediaUri: String, delayMs: Int) {
        val key = subtitleDelayPreferenceKey(mediaFileId, mediaUri) ?: return
        preferences.edit()
            .putInt(key, delayMs.coerceIn(-10_000, 10_000))
            .apply()
    }

    fun read(): PlayerSettings = PlayerSettings(
        defaultSpeed = preferences.getFloat("default_speed", 1f).coerceIn(0.25f, 2f),
        doubleTapSeekSeconds = preferences.getInt("double_tap_seek_seconds", 10).coerceIn(5, 30),
        autoHideSeconds = preferences.getInt("auto_hide_seconds", 3).coerceIn(1, 10),
        defaultFitMode = preferences.getString("default_fit_mode", "fit")
            ?.takeIf { it in setOf("fit", "fill", "zoom") } ?: "fit",
        videoZoom = finiteInRange(preferences.getFloat("video_zoom", 1f), 0.5f, 3f, 1f),
        videoHorizontalPosition = finiteInRange(
            preferences.getFloat("video_horizontal_position", 0f),
            -1f,
            1f,
            0f,
        ),
        videoVerticalPosition = finiteInRange(
            preferences.getFloat("video_vertical_position", 0f),
            -1f,
            1f,
            0f,
        ),
        brightnessGesturesEnabled = preferences.getBoolean("brightness_gestures_enabled", true),
        volumeGesturesEnabled = preferences.getBoolean("volume_gestures_enabled", true),
        subtitleFontSizeSp = preferences.getFloat("subtitle_font_size_sp", 23f).coerceIn(14f, 42f),
        subtitleFontFamily = preferences.getString("subtitle_font_family", "default")
            ?.takeIf { it in setOf("default", "sans_serif", "serif", "monospace") } ?: "default",
        subtitleTextColor = preferences.getString("subtitle_text_color", "white")
            ?.takeIf { it in subtitleTextColors } ?: "white",
        subtitleBackgroundColor = preferences.getString("subtitle_background_color", "black")
            ?.takeIf { it in setOf("black", "charcoal", "navy", "purple") } ?: "black",
        subtitleBackgroundOpacity = preferences.getFloat("subtitle_background_opacity", 0.72f).coerceIn(0f, 1f),
        subtitleOutlineWidthDp = preferences.getFloat("subtitle_outline_width_dp", 0f).coerceIn(0f, 4f),
        subtitleOutlineColor = preferences.getString("subtitle_outline_color", "black")
            ?.takeIf { it in setOf("black", "white", "yellow") } ?: "black",
        subtitleShadowEnabled = preferences.getBoolean("subtitle_shadow_enabled", true),
        subtitleVerticalPosition = preferences.getFloat("subtitle_vertical_position", 0.14f).coerceIn(0.05f, 0.45f),
        subtitlesEnabledByDefault = preferences.getBoolean("subtitles_enabled_by_default", true),
        autoPlayNextEpisode = preferences.getBoolean("auto_play_next_episode", true),
        nextEpisodeCountdownSeconds = preferences.getInt("next_episode_countdown_seconds", 8).coerceIn(3, 20),
        orientationMode = preferences.getString("orientation_mode", "system")
            ?.takeIf { it in setOf("system", "portrait", "landscape") } ?: "system",
    )

    fun save(settings: PlayerSettings) {
        preferences.edit()
            .putFloat("default_speed", settings.defaultSpeed.coerceIn(0.25f, 2f))
            .putInt("double_tap_seek_seconds", settings.doubleTapSeekSeconds.coerceIn(5, 30))
            .putInt("auto_hide_seconds", settings.autoHideSeconds.coerceIn(1, 10))
            .putString(
                "default_fit_mode",
                settings.defaultFitMode.takeIf { it in setOf("fit", "fill", "zoom") } ?: "fit",
            )
            .putFloat("video_zoom", finiteInRange(settings.videoZoom, 0.5f, 3f, 1f))
            .putFloat(
                "video_horizontal_position",
                finiteInRange(settings.videoHorizontalPosition, -1f, 1f, 0f),
            )
            .putFloat(
                "video_vertical_position",
                finiteInRange(settings.videoVerticalPosition, -1f, 1f, 0f),
            )
            .putBoolean("brightness_gestures_enabled", settings.brightnessGesturesEnabled)
            .putBoolean("volume_gestures_enabled", settings.volumeGesturesEnabled)
            .putFloat("subtitle_font_size_sp", settings.subtitleFontSizeSp.coerceIn(14f, 42f))
            .putString(
                "subtitle_font_family",
                settings.subtitleFontFamily.takeIf {
                    it in setOf("default", "sans_serif", "serif", "monospace")
                } ?: "default",
            )
            .putString(
                "subtitle_text_color",
                settings.subtitleTextColor.takeIf { it in subtitleTextColors } ?: "white",
            )
            .putString(
                "subtitle_background_color",
                settings.subtitleBackgroundColor.takeIf {
                    it in setOf("black", "charcoal", "navy", "purple")
                } ?: "black",
            )
            .putFloat("subtitle_background_opacity", settings.subtitleBackgroundOpacity.coerceIn(0f, 1f))
            .putFloat("subtitle_outline_width_dp", settings.subtitleOutlineWidthDp.coerceIn(0f, 4f))
            .putString(
                "subtitle_outline_color",
                settings.subtitleOutlineColor.takeIf { it in setOf("black", "white", "yellow") } ?: "black",
            )
            .putBoolean("subtitle_shadow_enabled", settings.subtitleShadowEnabled)
            .putFloat("subtitle_vertical_position", settings.subtitleVerticalPosition.coerceIn(0.05f, 0.45f))
            .putBoolean("subtitles_enabled_by_default", settings.subtitlesEnabledByDefault)
            .putBoolean("auto_play_next_episode", settings.autoPlayNextEpisode)
            .putInt("next_episode_countdown_seconds", settings.nextEpisodeCountdownSeconds.coerceIn(3, 20))
            .putString(
                "orientation_mode",
                settings.orientationMode.takeIf { it in setOf("system", "portrait", "landscape") } ?: "system",
            )
            .apply()
    }

}

private fun finiteInRange(value: Float, minimum: Float, maximum: Float, fallback: Float): Float =
    value.takeIf(Float::isFinite)?.coerceIn(minimum, maximum) ?: fallback

internal fun subtitleDelayPreferenceKey(mediaFileId: Long?, mediaUri: String): String? {
    if (mediaFileId != null) return "subtitle_delay_media_$mediaFileId"
    if (mediaUri.isBlank()) return null
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(mediaUri.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    return "subtitle_delay_uri_$digest"
}
