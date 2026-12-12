package com.claudesk.companion

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.util.Log
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.secrets.VaultKey
import com.claudesk.companion.secrets.VaultSelfTest

/**
 * WP3 verify hooks, **debug builds only** (release builds ignore the extras). Memory only: nothing is stored,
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

    fun handle(
        context: Context,
        intent: Intent?,
    ) {
        val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable || intent == null) return
        if (intent.hasExtra(IDLE_STOP_SEC)) {
            val sec = intent.getIntExtra(IDLE_STOP_SEC, 0)
            HidHub.debugIdleStopMs = if (sec > 0) sec * 1_000L else null
            Log.i(AppInfo.LOG_TAG, "debug override idleStopSec=${if (sec > 0) sec else "cleared"}")
        }
        if (intent.hasExtra(FAKE_PAIRED_MAC)) {
            val fake = intent.getStringExtra(FAKE_PAIRED_MAC)?.takeIf { it.isNotBlank() }
            HidHub.debugFakePairedMac = fake
            Log.i(AppInfo.LOG_TAG, "debug override fakePairedMac=${if (fake != null) "set" else "cleared"}")
        }
        if (intent.hasExtra(HID_DRY_RUN)) {
            val on = intent.getBooleanExtra(HID_DRY_RUN, false)
            HidHub.debugDryRun = on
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
