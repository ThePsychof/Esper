package com.thepsychof.esper.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast

object ScreenMirror {

    private fun isSamsung(): Boolean =
        Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /** Opens the system mirroring screen: Smart View on Samsung, Miracast/cast on others. */
    fun open(context: Context) {
        val intents = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                Toast.makeText(
                    context,
                    if (isSamsung()) "Choose your TV in Smart View, then return to Esper and press play"
                    else "Choose your TV (Miracast / Wireless display), then return to Esper and press play",
                    Toast.LENGTH_LONG,
                ).show()
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(
            context,
            "No screen mirroring found on this phone. Use a USB-C to HDMI cable.",
            Toast.LENGTH_LONG,
        ).show()
    }
}