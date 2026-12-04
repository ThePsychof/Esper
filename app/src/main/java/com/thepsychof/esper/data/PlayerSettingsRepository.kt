package com.thepsychof.esper.data

import android.content.Context

data class PlayerSettings(
    val defaultSpeed: Float = 1f,
    val doubleTapSeekSeconds: Int = 10,
    val autoHideSeconds: Int = 3,
    val defaultFitMode: String = "fit",
    val brightnessGesturesEnabled: Boolean = true,
    val volumeGesturesEnabled: Boolean = true,
    val subtitleFontSizeSp: Float = 23f,
    val subtitleTextColor: String = "white",
    val subtitleBackgroundOpacity: Float = 0.72f,
    val subtitleShadowEnabled: Boolean = true,
    val subtitleVerticalPosition: Float = 0.14f,
    val subtitleDelayMs: Int = 0,
    val autoPlayNextEpisode: Boolean = true,
    val nextEpisodeCountdownSeconds: Int = 8,
    val orientationMode: String = "system",
)

class PlayerSettingsRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "esper_player_settings",
        Context.MODE_PRIVATE,
    )

    fun read(): PlayerSettings = PlayerSettings(
        defaultSpeed = preferences.getFloat("default_speed", 1f).coerceIn(0.25f, 2f),
        doubleTapSeekSeconds = preferences.getInt("double_tap_seek_seconds", 10).coerceIn(5, 30),
        autoHideSeconds = preferences.getInt("auto_hide_seconds", 3).coerceIn(1, 10),
        defaultFitMode = preferences.getString("default_fit_mode", "fit")
            ?.takeIf { it in setOf("fit", "fill", "zoom", "stretch") } ?: "fit",
        brightnessGesturesEnabled = preferences.getBoolean("brightness_gestures_enabled", true),
        volumeGesturesEnabled = preferences.getBoolean("volume_gestures_enabled", true),
        subtitleFontSizeSp = preferences.getFloat("subtitle_font_size_sp", 23f).coerceIn(18f, 32f),
        subtitleTextColor = preferences.getString("subtitle_text_color", "white")
            ?.takeIf { it in setOf("white", "yellow", "cyan") } ?: "white",
        subtitleBackgroundOpacity = preferences.getFloat("subtitle_background_opacity", 0.72f).coerceIn(0f, 0.9f),
        subtitleShadowEnabled = preferences.getBoolean("subtitle_shadow_enabled", true),
        subtitleVerticalPosition = preferences.getFloat("subtitle_vertical_position", 0.14f).coerceIn(0.05f, 0.45f),
        subtitleDelayMs = preferences.getInt("subtitle_delay_ms", 0).coerceIn(-5_000, 5_000),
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
                settings.defaultFitMode.takeIf { it in setOf("fit", "fill", "zoom", "stretch") } ?: "fit",
            )
            .putBoolean("brightness_gestures_enabled", settings.brightnessGesturesEnabled)
            .putBoolean("volume_gestures_enabled", settings.volumeGesturesEnabled)
            .putFloat("subtitle_font_size_sp", settings.subtitleFontSizeSp.coerceIn(18f, 32f))
            .putString(
                "subtitle_text_color",
                settings.subtitleTextColor.takeIf { it in setOf("white", "yellow", "cyan") } ?: "white",
            )
            .putFloat("subtitle_background_opacity", settings.subtitleBackgroundOpacity.coerceIn(0f, 0.9f))
            .putBoolean("subtitle_shadow_enabled", settings.subtitleShadowEnabled)
            .putFloat("subtitle_vertical_position", settings.subtitleVerticalPosition.coerceIn(0.05f, 0.45f))
            .putInt("subtitle_delay_ms", settings.subtitleDelayMs.coerceIn(-5_000, 5_000))
            .putBoolean("auto_play_next_episode", settings.autoPlayNextEpisode)
            .putInt("next_episode_countdown_seconds", settings.nextEpisodeCountdownSeconds.coerceIn(3, 20))
            .putString(
                "orientation_mode",
                settings.orientationMode.takeIf { it in setOf("system", "portrait", "landscape") } ?: "system",
            )
            .apply()
    }
}
