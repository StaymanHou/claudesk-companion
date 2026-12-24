package com.claudesk.companion

import android.content.Context
import android.content.Intent
import android.util.Log
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.secrets.VaultKey
import com.claudesk.companion.secrets.VaultSelfTest

/**
 * WP3 verify hooks, **debug builds only** (src/debug: the release app has no such code). Memory only: nothing is stored,
 * so a process restart clears them.
 *
 *   am start … --ei idleStopSec 20                 idle stop after 20 s instead of the setting (0 clears)
 *   am start … --es fakePairedMac 00:00:00:00:00:01 a stand-in remembered Mac that never connects
 *   am start … --es fakePairedMac "''"           clears it (over adb a bare "" is dropped and am start fails)
 *   am start … --ez hidConnect true               connect to the remembered Mac now, sending nothing
 *   am start … --ez hidDryRun true|false          dry run: nothing reaches the Mac; each send logs a summary
 *   am start … --ez hidDisconnect true|false      (WP5) the Mac panel's Disconnect (true) or Connect (false), so a
 *                                                  device check can see the controls disabled without tapping
 *   am start … --ez vaultSelfTest true            (M3 WP2) make a throwaway Keystore key with the vault's flags, log
 *                                                  its properties and that an unauthenticated use is refused, delete it.
 *                                                  Never touches the stored password.
 */
object DebugOverrides {
    const val IDLE_STOP_SEC = "idleStopSec"
    const val FAKE_PAIRED_MAC = "fakePairedMac"
    const val HID_CONNECT = "hidConnect"
    const val HID_DRY_RUN = "hidDryRun"
    const val HID_DISCONNECT = "hidDisconnect"
    const val VAULT_SELF_TEST = "vaultSelfTest"

    /**
     * A start with neither an action nor extras: Android's own, right after an install over the running app (its system
     * UI relaunches the activity that was on top, seen on the Pixel 2026-12-24), or a plain `am start -n`. Nobody asked
     * for the keyboard, and the release app may hold the link, so the debug HID service stays off until Connect,
     * `--ez hidDisconnect false` or a launch from the icon (which has an action).
     */
    fun isBareStart(
        action: String?,
        noExtras: Boolean,
    ): Boolean = action == null && noExtras

    fun handle(
        context: Context,
        intent: Intent?,
    ) {
        if (intent == null) return
        if (isBareStart(intent.action, intent.extras?.isEmpty != false)) {
            Log.i(AppInfo.LOG_TAG, "debug bare start: HID service left off")
            HidHub.disconnect()
        }
        if (intent.hasExtra(IDLE_STOP_SEC)) {
            val sec = intent.getIntExtra(IDLE_STOP_SEC, 0)
            DebugHooks.idleStopMs = if (sec > 0) sec * 1_000L else null
            Log.i(AppInfo.LOG_TAG, "debug override idleStopSec=${if (sec > 0) sec else "cleared"}")
        }
        if (intent.hasExtra(FAKE_PAIRED_MAC)) {
            val fake = intent.getStringExtra(FAKE_PAIRED_MAC)?.takeIf { it.isNotBlank() }
            DebugHooks.fakePairedMac = fake
            HidHub.pairedMacOverridden()
            Log.i(AppInfo.LOG_TAG, "debug override fakePairedMac=${if (fake != null) "set" else "cleared"}")
        }
        if (intent.hasExtra(HID_DRY_RUN)) {
            val on = intent.getBooleanExtra(HID_DRY_RUN, false)
            DebugHooks.dryRun = on
            Log.i(AppInfo.LOG_TAG, "debug override hidDryRun=${if (on) "on" else "off"}")
        }
        if (intent.hasExtra(HID_DISCONNECT)) {
            val off = intent.getBooleanExtra(HID_DISCONNECT, false)
            Log.i(AppInfo.LOG_TAG, "debug hidDisconnect=$off")
            if (off) {
                HidHub.disconnect()
            } else if (HidHub.userStopped.value) {
                HidHub.connect(context)
            }
        }
        if (intent.getBooleanExtra(VAULT_SELF_TEST, false)) {
            Log.i(AppInfo.LOG_TAG, VaultSelfTest.run(VaultKey()))
        }
        if (intent.getBooleanExtra(HID_CONNECT, false)) {
            Log.i(AppInfo.LOG_TAG, "debug hidConnect")
            HidHub.reconnect()
        }
    }
}
