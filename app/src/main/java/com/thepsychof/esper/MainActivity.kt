package com.thepsychof.esper

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.thepsychof.esper.ui.EsperApp
import com.thepsychof.esper.ui.theme.EsperTheme

class MainActivity : ComponentActivity() {
    private val traktCallback = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only read intent data on a fresh launch, not on configuration-change
        // recreation. If savedInstanceState is non-null the activity is being
        // recreated (e.g., screen rotation) and the OAuth callback has already
        // been handled; re-reading intent.data would re-trigger sync navigation.
        if (savedInstanceState == null) {
            traktCallback.value = intent?.data
        }
        enableEdgeToEdge()
        setContent {
            EsperTheme {
                EsperApp(
                    traktAuthorizationCallback = traktCallback.value,
                    onTraktCallbackHandled = {
                        traktCallback.value = null
                        // Strip the URI from the activity's stored intent so that
                        // any future recreation (e.g., permission dialog, rotation)
                        // does not re-deliver the callback.
                        setIntent(intent?.let { Intent(it).apply { data = null } })
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        traktCallback.value = intent.data
    }
}
