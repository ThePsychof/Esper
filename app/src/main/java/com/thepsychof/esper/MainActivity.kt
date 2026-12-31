package com.thepsychof.esper

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.thepsychof.esper.ui.EsperApp
import com.thepsychof.esper.ui.theme.EsperTheme

class MainActivity : ComponentActivity() {
    private val traktCallback = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory.preloadNativeLibraries()
        val fromHistory = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) traktCallback.value = intent?.data
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                EsperTheme {
                    EsperApp(
                        traktAuthorizationCallback = traktCallback.value,
                        onTraktCallbackHandled = {
                            traktCallback.value = null
                            setIntent(intent?.let { Intent(it).apply { data = null } })
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        traktCallback.value = intent.data
    }
}
