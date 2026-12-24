package com.claudesk.companion

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.claudesk.companion.companion.CompanionHub
import com.claudesk.companion.companion.DictationHub
import com.claudesk.companion.hid.HidHub
import com.claudesk.companion.hid.HidService
import com.claudesk.companion.hid.HidState
import com.claudesk.companion.link.GmsQrScanner
import com.claudesk.companion.link.LinkHub
import com.claudesk.companion.link.LocalNetworkAsk
import com.claudesk.companion.link.scanToPair
import com.claudesk.companion.ui.CompanionApp
import com.claudesk.companion.ui.StripActions
import com.claudesk.companion.ui.theme.CompanionTheme

class MainActivity : ComponentActivity() {
    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onPermissionResult() }

    private val askAdvertise =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) requestDiscoverable() else HidHub.pairingCancelled()
        }

    // M4 WP5: RECORD_AUDIO is asked at the first Dictate tap, never at launch.
    private val askMic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> CompanionHub.controller.dictation.onMicResult(ok) }

    private val micHook: () -> Unit = { askMic.launch(Manifest.permission.RECORD_AUDIO) }

    private val discoverable =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            // The result code is the granted duration in seconds, or RESULT_CANCELED.
            if (r.resultCode > 0) HidHub.startPairing(r.resultCode) else HidHub.pairingCancelled()
        }

    // M5 WP4 (D-c): the Wi-Fi leg's local-network grant is asked only from the strip's Allow, never on its own. A grant
    // reconnects, Wi-Fi first; a denial keeps the notice, and once Android stops showing the dialog the app's
    // settings page opens, as the HID Allow does (WP5 Phase 1). No address in the log, only the answer.
    private val askLocalNetwork =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            Log.i(AppInfo.LOG_TAG, "link: local network grant=${if (ok) "yes" else "no"}")
            val rationale = shouldShowRequestPermissionRationale(LinkHub.ACCESS_LOCAL_NETWORK)
            when (LocalNetworkAsk.afterResult(ok, rationale)) {
                LocalNetworkAsk.Outcome.Reconnect -> LinkHub.localNetworkGranted(this)
                LocalNetworkAsk.Outcome.KeepNotice -> Unit
                LocalNetworkAsk.Outcome.OpenSettings -> {
                    Log.i(AppInfo.LOG_TAG, "link: local network settings opened")
                    openAppSettings()
                }
            }
        }

    /** True after the operator tapped "Allow" on the strip: a second denial then opens the app's settings. */
    private var askedFromStrip = false

    private val stripActions =
        StripActions(
            askPermission = {
                askedFromStrip = true
                askBluetooth()
            },
            turnOnBluetooth = { turnOnBluetooth() },
            connect = { HidHub.connect(this) },
            pair = { pairMac() },
            askLocalNetwork = { askLocalNetwork.launch(LinkHub.ACCESS_LOCAL_NETWORK) },
            scanQr = { scanPairingCode() },
        )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CompanionHub.attach(this)
        DictationHub.askMic = micHook
        setContent { CompanionTheme { CompanionApp(stripActions) } }
        ProbeClip.handle(this, intent)
        DebugOverrides.handle(this, intent)
        CompanionDebugExtras.handle(this, intent)
        if (wanted().any { !granted(it) }) askBluetooth()
    }

    override fun onStart() {
        super.onStart()
        HidHub.uiStarted()
        // M5 WP4: the Claudesk link runs while the UI is in front (one leg at a time, retries), plus the idle stop after it leaves.
        LinkHub.uiStarted(this)
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            HidHub.setStateIfNoService(HidState.Error(HidState.Reason.PermissionMissing))
        } else if (!HidHub.userStopped.value) {
            HidService.start(this)
        }
    }

    override fun onStop() {
        // M4 WP5 AC 12: the mic runs only while Companion mode is in front; what was said still types.
        CompanionHub.controller.dictation.leave()
        HidHub.uiStopped()
        LinkHub.uiStopped()
        super.onStop()
    }

    override fun onDestroy() {
        // A clear-task relaunch can create the new activity before this one is destroyed: clear only our own hook.
        if (DictationHub.askMic === micHook) DictationHub.askMic = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ProbeClip.handle(this, intent)
        DebugOverrides.handle(this, intent)
        CompanionDebugExtras.handle(this, intent)
    }

    /** POST_NOTIFICATIONS (API 33+) is asked for but not required: a denial only hides the notification. */
    private fun wanted() =
        buildList {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }

    private fun askBluetooth() = askPermissions.launch(wanted().toTypedArray())

    private fun onPermissionResult() {
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            if (!HidHub.userStopped.value) HidService.start(this)
            return
        }
        HidHub.setStateIfNoService(HidState.Error(HidState.Reason.PermissionMissing))
        // After "Don't allow" twice Android stops showing the dialog; the app's settings page is the way back.
        if (askedFromStrip && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) {
            openAppSettings()
        }
        askedFromStrip = false
    }

    private fun openAppSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    /** Pair a Mac (AC10): BLUETOOTH_ADVERTISE, then the system's "make visible" prompt; the Mac does the rest. */
    private fun pairMac() {
        if (HidHub.userStopped.value) HidHub.connect(this)
        if (granted(
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
        ) {
            requestDiscoverable()
        } else {
            askAdvertise.launch(Manifest.permission.BLUETOOTH_ADVERTISE)
        }
    }

    @SuppressLint("MissingPermission") // reached only after BLUETOOTH_ADVERTISE is granted (pairMac)
    private fun requestDiscoverable() {
        discoverable.launch(
            Intent(
                BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE,
            ).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, DISCOVERABLE_SECONDS),
        )
    }

    @SuppressLint("MissingPermission") // only offered in the BluetoothOff state, which needs BLUETOOTH_CONNECT granted
    private fun turnOnBluetooth() {
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    /** WP5: Google's code scanner; a scanned code starts the pairing, a cancel changes nothing. */
    private fun scanPairingCode() {
        GmsQrScanner(this).scanToPair { LinkHub.pairUri(this, it) }
    }

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val DISCOVERABLE_SECONDS = 120
    }
}
