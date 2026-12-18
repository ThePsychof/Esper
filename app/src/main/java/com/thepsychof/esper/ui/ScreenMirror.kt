package com.thepsychof.esper.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast

object ScreenMirror {

    private fun isSamsung(): Boolean =
        Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /**
     * Samsung: pulls down Quick Settings so the user taps the Smart View tile
     * (Smart View has no public intent). Other phones: Miracast "wireless display"
     * page when the phone has it, otherwise the same Quick Settings panel.
     * Never opens Google Cast.
     */
    fun open(context: Context, disconnect: Boolean = false) {
        if (!isSamsung() && !disconnect) {
            try {
                context.startActivity(
                    Intent("android.settings.WIFI_DISPLAY_SETTINGS")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                toast(context, "Pick your TV, then come back to Esper and press play")
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        val opened = expandQuickSettings(context)
        val tile = if (isSamsung()) "Smart View" else "Screen mirroring / Wireless display"
        val action = if (disconnect) "tap $tile, then Disconnect" else "tap $tile and pick your TV"
        toast(
            context,
            if (opened) action.replaceFirstChar { it.uppercase() }
            else "Swipe down to open Quick settings, then $action",
        )
    }

    private fun expandQuickSettings(context: Context): Boolean = try {
        val service = context.getSystemService("statusbar")
        if (service == null) {
            false
        } else {
            Class.forName("android.app.StatusBarManager")
                .getMethod("expandSettingsPanel")
                .invoke(service)
            true
        }
    } catch (_: Throwable) {
        false
    }

    private fun toast(context: Context, text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}