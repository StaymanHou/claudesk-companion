package com.claudesk.companion.companion

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import com.claudesk.companion.AppInfo
import com.claudesk.companion.DebugHooks

/**
 * Opens a session in the official Claude app (M6; `claude://code/<id>`, `probes.md` §M6 Remote Control trial). The intent
 * names the app, so no chooser and no other app can take it, and it needs no permission and no `<queries>` entry.
 * The ID is never logged.
 */
class ClaudeAppLauncher : SessionOpener {
    @Volatile
    private var context: Context? = null

    fun attach(c: Context) {
        context = c.applicationContext
    }

    /** Companion's screen is on and resumed (`CompanionMode` keeps it). */
    @Volatile
    var companionInFront = false

    override fun inFront() = companionInFront

    override fun open(sessionId: String): Boolean {
        if (DebugHooks.recordSessionOpen) {
            Log.i(AppInfo.LOG_TAG, "companion rc open recorded")
            return true
        }
        val app = context ?: return false
        val intent =
            Intent(Intent.ACTION_VIEW, "claude://code/$sessionId".toUri())
                .setPackage(PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            app.startActivity(intent)
            Log.i(AppInfo.LOG_TAG, "companion rc open sent")
            true
        } catch (e: ActivityNotFoundException) {
            failed(e)
        } catch (e: SecurityException) {
            failed(e)
        }
    }

    private fun failed(e: Exception): Boolean {
        Log.i(AppInfo.LOG_TAG, "companion rc open failed err=${e.javaClass.simpleName}")
        return false
    }

    private companion object {
        const val PACKAGE = "com.anthropic.claude"
    }
}
