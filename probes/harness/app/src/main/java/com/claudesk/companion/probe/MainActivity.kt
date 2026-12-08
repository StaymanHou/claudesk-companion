package com.claudesk.companion.probe

import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The app's log tag: `adb logcat -s Companion:*`. */
const val TAG = "Companion"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(
            TAG,
            "harness started version=${BuildConfig.VERSION_NAME} " +
                "id=${BuildConfig.APPLICATION_ID} sdk=${Build.VERSION.SDK_INT}",
        )
        setContent {
            // Dark only, like Claudesk and the product app.
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Companion probe harness", style = MaterialTheme.typography.headlineSmall)
                        Text("Milestone 1 throwaway. WP4 adds capability screens here.")
                        Text("Android API ${Build.VERSION.SDK_INT} · ${BuildConfig.VERSION_NAME}")
                    }
                }
            }
        }
    }
}
