package com.claudesk.companion.hid

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.claudesk.companion.AppInfo
import com.claudesk.companion.DebugHooks
import com.claudesk.companion.MainActivity
import com.claudesk.companion.R
import com.claudesk.companion.settings.CompanionSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

/**
 * The phone as a Bluetooth keyboard + mouse (arch: "HidService"). A foreground service of type
 * `connectedDevice`.
 *
 * **Thread confinement:** one HID thread ([thread]) owns the profile proxy, `registerApp`,
 * `connect`, `disconnect`, `unregisterApp` and every `sendReport`; the stack's callbacks run on it
 * too (its [executor]). Everything below marked "HID thread" is touched nowhere else, including the
 * settings it mirrors ([pairedMac], [autoAdopt], [connectTimeoutMs]): they are read once at start and
 * the HID thread is their only writer after that. Other threads only [enqueue] and read [HidHub.state].
 *
 * **Queue:** every [HidItem] is its own message on the HID thread. An item's steps run without a break
 * (atomic key items), and Bluetooth callbacks, timeouts and Forget run between items, never inside one.
 *
 * **State:** only the instance attached to [HidHub] writes the shared state ([setState]); an old
 * instance still tearing down can't overwrite a newer one's.
 *
 * **Link:** [LinkController] decides (proactive connect, settle until the Mac is ready, block input
 * until then: prior `visible-block-over-silent-buffer`); this class carries its actions out.
 *
 * **Logging:** tag `Companion`; a host is described only by its device class, never by name or
 * address, and report contents are never logged.
 *
 * Starts only after `BLUETOOTH_CONNECT` is granted (MainActivity asks first); [onCreate] checks again.
 */
@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked in onCreate before any Bluetooth call.
class HidService :
    Service(),
    HidLink {
    private val thread = HandlerThread("hid")
    private lateinit var handler: Handler
    private lateinit var executor: Executor
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var settings: CompanionSettings
    private var adapter: BluetoothAdapter? = null

    // HID thread only: the mirrored settings, valid once [settingsLoaded].
    private var pairedMac: String? = null
    private var autoAdopt: Boolean = true
    private var connectTimeoutMs: Long = LinkController.DEFAULT_TIMEOUT_MS
    private var settingsLoaded = false

    // HID thread only: the end of the Pair a Mac window (System.currentTimeMillis), or 0.
    private var pairingUntil = 0L

    @Volatile private var idleStopMinutes: Int = CompanionSettings.DEFAULT_IDLE_STOP_MINUTES

    /** The Mac reports go to: a debug override (never stored) or the remembered one. */
    private val effectiveMac: String? get() = DebugHooks.fakePairedMac ?: pairedMac

    // Main thread only.
    private val main = Handler(Looper.getMainLooper())
    private val idle =
        IdleStopPolicy(
            limitMs = { DebugHooks.idleStopMs ?: (idleStopMinutes * 60_000L) },
            now = { System.currentTimeMillis() },
        )
    private val idleCheck = Runnable { if (idle.shouldStop()) stopFor("idle") else scheduleIdleCheck() }
    private var receiverRegistered = false

    // HID thread only.
    private lateinit var link: LinkController
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var registered = false
    private var proxyRequested = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = CompanionSettings(this)
        adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (!goForeground()) {
            stopSelf()
            return
        }
        thread.start()
        handler = Handler(thread.looper)
        executor = Executor { handler.post(it) }
        link = LinkController(timeoutMs = { connectTimeoutMs }, now = { System.currentTimeMillis() })
        // Attached once the HID thread can take items: from here on this instance owns HidHub's state.
        HidHub.attach(this)
        scope.launch {
            val loaded = settings.linkSettings()
            handler.post {
                pairedMac = loaded.pairedMac
                autoAdopt = loaded.autoAdopt
                connectTimeoutMs = loaded.connectTimeoutMs
                settingsLoaded = true
                HidHub.setPaired(loaded.pairedMac != null)
                register()
            }
        }
        scope.launch { settings.idleStopMinutes.collect { idleStopMinutes = it } }
        ContextCompat.registerReceiver(
            this,
            bluetoothState,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        if (!HidHub.uiVisible) onUiVisibility(false)
        log("HID service started")
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_DISCONNECT) HidHub.disconnect()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        HidHub.detach(this)
        main.removeCallbacks(idleCheck)
        if (receiverRegistered) unregisterReceiver(bluetoothState)
        if (thread.isAlive) {
            handler.post { teardown() }
            thread.quitSafely()
        }
        scope.cancel()
        log("HID service stopped")
        super.onDestroy()
    }

    /**
     * Send [items] to the Mac, in order, each as its own HID-thread message; any that arrive while the link
     * isn't ready are refused, never queued (any thread). Returns how many the HID thread took: none, or only the
     * first ones, once it has quit; the caller shows that.
     */
    override fun enqueue(items: List<HidItem>): Int {
        val refused =
            items.indexOfFirst { item ->
                !handler.post {
                    when (item) {
                        is HidItem.Secret -> execSecret(item)
                        else -> exec(link.onInput(item, effectiveMac != null))
                    }
                }
            }
        return if (refused < 0) items.size else refused
    }

    /** Disconnect (strip, Mac panel, notification): unregister and stop now. */
    override fun stopByUser() {
        main.post { stopFor("user disconnect") }
    }

    /** Pair a Mac: for [seconds] the first computer that connects is adopted (any thread). */
    override fun openPairingWindow(seconds: Int) {
        handler.post {
            pairingUntil = System.currentTimeMillis() + seconds * 1_000L
            log("HID pairing window open ${seconds}s")
            handler.removeCallbacks(pairingTimeout)
            handler.postDelayed(pairingTimeout, seconds * 1_000L)
        }
    }

    private val pairingTimeout =
        Runnable {
            if (pairingUntil != 0L && System.currentTimeMillis() >= pairingUntil) {
                pairingUntil = 0L
                log("HID pairing window closed (no new Mac paired)")
                HidHub.setPairingMessage(if (pairedMac == null) HidHub.PAIRING_TIMED_OUT else HidHub.PAIRING_KEPT)
            }
        }

    /** Forget this Mac (any thread): nothing remembered, no automatic adoption, the link dropped. */
    override fun forgetMac() {
        handler.post {
            pairedMac = null
            autoAdopt = false
            HidHub.setPaired(false)
            scope.launch { settings.forgetMac() }
            host?.let { hid?.disconnect(it) }
            dropLink()
            syncState()
            log("HID pairedMac cleared (forget; auto-adopt off)")
        }
    }

    /** Connect now if the link is down, sending nothing (Reconnect, debug `hidConnect`; any thread). */
    override fun reconnect() {
        handler.post { connectIfWanted(force = true) }
    }

    /** HID thread: connect proactively while the UI is in front (or when asked), so the link is ready before a key. */
    private fun connectIfWanted(force: Boolean = false) {
        if (hid == null || !registered) return
        if (!force && !HidHub.uiVisible) return
        exec(link.requestConnect(effectiveMac != null))
    }

    /** The app's UI came to the front or left it (any thread). */
    override fun onUiVisibility(visible: Boolean) {
        main.post {
            if (visible) {
                idle.onUiBack()
                main.removeCallbacks(idleCheck)
                handler.post { connectIfWanted() }
            } else {
                scheduleIdleCheck()
            }
        }
    }

    /** The debug `fakePairedMac` extra changed [effectiveMac]: a link to any other Mac is dropped, then connect to that one. */
    override fun onPairedMacOverridden() {
        handler.post {
            host?.takeIf { !isPaired(it) }?.let {
                log("HID link dropped (another Mac stands in)")
                hid?.disconnect(it)
                dropLink()
                syncState()
            }
            connectIfWanted()
        }
    }

    private fun scheduleIdleCheck() {
        main.removeCallbacks(idleCheck)
        main.postDelayed(idleCheck, idle.onUiGone().coerceAtLeast(MIN_IDLE_CHECK_MS))
    }

    private fun stopFor(reason: String) {
        log("HID service stopping ($reason)")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Bluetooth turned off or on while we run (spec Assumed #8). */
    private val bluetoothState =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                    BluetoothAdapter.STATE_ON ->
                        handler.post {
                            if (hid == null) register()
                            handler.removeCallbacks(rebind)
                            // Normally the stack reconnects our existing proxy; if it hasn't within the bind
                            // timeout, ask for a fresh one.
                            handler.postDelayed(rebind, BIND_TIMEOUT_MS)
                        }
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF ->
                        handler.post {
                            dropLink(proxyGone = true)
                            setState(HidState.Error(HidState.Reason.BluetoothOff))
                        }
                }
            }
        }

    private fun goForeground(): Boolean {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            HidHub.setStateIfNoService(HidState.Error(HidState.Reason.PermissionMissing))
            // startForeground is still required after startForegroundService, or the system kills the app.
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Keyboard link", NotificationManager.IMPORTANCE_LOW))
        val open =
            PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(getString(R.string.app_name)) // "Companion DEBUG" in the debug build
                .setContentText("Keyboard and pointer for the Mac")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(
                    Notification.Action
                        .Builder(
                            null,
                            "Disconnect",
                            PendingIntent.getService(
                                this,
                                1,
                                Intent(this, HidService::class.java).setAction(ACTION_DISCONNECT),
                                PendingIntent.FLAG_IMMUTABLE,
                            ),
                        ).build(),
                ).build()
        return try {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } catch (e: SecurityException) {
            log("HID service can't go foreground: ${e.javaClass.simpleName}")
            HidHub.setStateIfNoService(HidState.Error(HidState.Reason.PermissionMissing))
            false
        }
    }

    // ---- HID thread ----

    /** Get the profile proxy, once the settings are loaded (they decide which host is adopted). */
    private fun register() {
        if (!settingsLoaded) return
        val a = adapter
        if (a == null || !a.isEnabled) return setState(HidState.Error(HidState.Reason.BluetoothOff))
        val listener =
            object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(
                    profile: Int,
                    proxy: BluetoothProfile,
                ) {
                    handler.post { onProxy(proxy as BluetoothHidDevice) }
                }

                override fun onServiceDisconnected(profile: Int) {
                    handler.post {
                        dropLink(proxyGone = true)
                        val on = adapter?.isEnabled == true
                        setState(if (on) HidState.Unregistered else HidState.Error(HidState.Reason.BluetoothOff))
                        log("HID proxy disconnected")
                    }
                }
            }
        // One proxy request per service: after Bluetooth turns off and on, the stack reconnects the existing
        // proxy by itself. Requesting a second one registered twice (a 10 ms RegisterFailed, verify-self 2026-12-11).
        if (proxyRequested) return
        proxyRequested = true
        if (!a.getProfileProxy(this, listener, BluetoothProfile.HID_DEVICE)) {
            return setState(HidState.Error(HidState.Reason.NoHidRole))
        }
        // getProfileProxy returns true even when the stack has no HID Device service (seen on the
        // <oneplus>, M1 WP4): silence after a few seconds is the answer.
        handler.postDelayed(bindTimeout, BIND_TIMEOUT_MS)
    }

    private val rebind =
        Runnable {
            if (hid == null && adapter?.isEnabled == true) {
                log("HID proxy not back after Bluetooth on: requesting a fresh one")
                proxyRequested = false
                register()
            }
        }

    private val bindTimeout =
        Runnable {
            if (hid == null) {
                log("HID proxy bind timeout (no HID device role)")
                setState(HidState.Error(HidState.Reason.NoHidRole))
            }
        }

    private fun onProxy(h: BluetoothHidDevice) {
        handler.removeCallbacks(bindTimeout)
        if (hid != null) return log("HID duplicate proxy connection ignored")
        hid = h
        val sdp =
            BluetoothHidDeviceAppSdpSettings(
                "Claudesk Companion",
                "Keyboard and pointer",
                "Claudesk Companion",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                HidDescriptor.bytes(),
            )
        val ok = h.registerApp(sdp, null, null, executor, callback)
        log("HID registerApp ok=$ok")
        if (!ok) setState(HidState.Error(HidState.Reason.RegisterFailed))
    }

    private val callback =
        object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(
                pluggedDevice: BluetoothDevice?,
                registered: Boolean,
            ) {
                this@HidService.registered = registered
                log("HID app ${if (registered) "registered" else "unregistered"} plugged=${pluggedDevice?.let(::hostClass) ?: "none"}")
                if (!registered) {
                    dropLink()
                    return setState(HidState.Unregistered)
                }
                if (host == null) setState(HidState.Registered)
                // The Mac doesn't connect to a newly registered HID app by itself (verify-self 2026-12-11), so
                // waiting for its connection never adopts the Mac bonded in M1. The stack reports that bonded
                // host as the plugged device: adopt it when nothing is stored (Computer class only).
                if (pluggedDevice != null &&
                    HostPolicy.decide(
                        effectiveMac,
                        pluggedDevice.address,
                        isComputer(pluggedDevice),
                        connected = false,
                        autoAdopt = autoAdopt,
                    ) ==
                    HostPolicy.Decision.Adopt
                ) {
                    adopt(pluggedDevice, "plugged")
                }
                connectIfWanted()
                val h = hid
                if (pluggedDevice != null && h != null && h.getConnectionState(pluggedDevice) == BluetoothProfile.STATE_CONNECTED) {
                    onConnected(pluggedDevice)
                }
            }

            // What the host sends after connecting: logged (never the data) to find when the Mac is ready for keys.
            override fun onSetProtocol(
                device: BluetoothDevice,
                protocol: Byte,
            ) {
                log("HID host setProtocol protocol=$protocol host=${hostClass(device)}")
            }

            override fun onGetReport(
                device: BluetoothDevice,
                type: Byte,
                id: Byte,
                bufferSize: Int,
            ) {
                log("HID host getReport type=$type id=$id")
            }

            override fun onSetReport(
                device: BluetoothDevice,
                type: Byte,
                id: Byte,
                data: ByteArray,
            ) {
                log("HID host setReport type=$type id=$id len=${data.size}")
            }

            override fun onInterruptData(
                device: BluetoothDevice,
                reportId: Byte,
                data: ByteArray,
            ) {
                log("HID host interruptData id=$reportId len=${data.size}")
            }

            override fun onVirtualCableUnplug(device: BluetoothDevice) {
                log("HID host virtualCableUnplug host=${hostClass(device)}")
            }

            override fun onConnectionStateChanged(
                device: BluetoothDevice,
                state: Int,
            ) {
                log("HID conn state=${stateName(state)} host=${hostClass(device)}")
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> onConnected(device)
                    BluetoothProfile.STATE_CONNECTING -> if (isPaired(device)) setState(HidState.Connecting)
                    BluetoothProfile.STATE_DISCONNECTED -> onDisconnected(device)
                }
            }
        }

    private fun onConnected(device: BluetoothDevice) {
        val pairing = pairingUntil != 0L && System.currentTimeMillis() < pairingUntil
        when (HostPolicy.decide(effectiveMac, device.address, isComputer(device), pairing = pairing, autoAdopt = autoAdopt)) {
            HostPolicy.Decision.Adopt -> {
                // One Mac at a time: the one connected until now goes, and the new link settles from the start.
                host?.takeIf { it.address != device.address }?.let {
                    hid?.disconnect(it)
                    dropLink()
                }
                adopt(device, if (pairing) "pairing" else "connected")
                if (pairing) {
                    pairingUntil = 0L
                    handler.removeCallbacks(pairingTimeout)
                    HidHub.setPairingMessage(HidHub.PAIRED)
                }
            }
            HostPolicy.Decision.Accept -> Unit
            HostPolicy.Decision.Reject, HostPolicy.Decision.Ignore -> {
                log("HID other host connected host=${hostClass(device)} → disconnecting")
                hid?.disconnect(device)
                return
            }
        }
        host = device
        exec(link.onConnected())
        syncState()
    }

    private fun adopt(
        device: BluetoothDevice,
        how: String,
    ) {
        val address = device.address
        pairedMac = address
        HidHub.setPaired(true)
        scope.launch { settings.setPairedMac(address) }
        log("HID pairedMac adopted ($how) host=${hostClass(device)}")
    }

    private fun onDisconnected(device: BluetoothDevice) {
        if (host?.address != device.address) return
        dropLink()
        syncState()
        // The link dropped (Mac asleep, out of range): one attempt to bring it back while the UI is in front.
        connectIfWanted()
    }

    /** HidState from the link phase: only a ready link is "Connected" (keys enabled). */
    private fun syncState() {
        if (!registered) return
        setState(
            when (link.phase) {
                LinkController.Phase.Down -> HidState.Registered
                LinkController.Phase.Connecting, LinkController.Phase.Settling -> HidState.Connecting
                LinkController.Phase.Ready -> HidState.Connected
            },
        )
    }

    private fun exec(actions: List<LinkController.Action>) {
        for (a in actions) {
            when (a) {
                is LinkController.Action.Send -> sendItem(a.item)
                LinkController.Action.Connect -> connect()
                is LinkController.Action.Schedule -> handler.postDelayed({ exec(link.onTick()) }, a.delayMs)
                is LinkController.Action.Log -> log(a.line)
                is LinkController.Action.Refused -> {
                    val why = if (a.reason == LinkController.Refusal.NoPairedMac) "no paired Mac" else "not ready"
                    log("HID input refused ($why, ${a.reports} reports)")
                    HidHub.setNotice(if (a.reason == LinkController.Refusal.NoPairedMac) HidHub.NO_PAIRED_MAC else HidHub.NOT_READY)
                }
                LinkController.Action.Failed -> {
                    HidHub.connectFailed()
                    syncState()
                }
                LinkController.Action.Ready -> {
                    HidHub.setNotice(null)
                    syncState()
                }
            }
        }
    }

    private fun connect() {
        val h = hid
        val address = effectiveMac
        val a = adapter
        if (h == null || address == null || a == null) return log("HID connect skipped (not registered)")
        val ok = h.connect(a.getRemoteDevice(address))
        log("HID connect requested ok=$ok")
        syncState()
    }

    /**
     * The stored password (M3 WP4): refused like any input when the link isn't ready (finished as refused,
     * keys zeroed), otherwise typed by [SecretRun] one key at a time until done or the first failed
     * `sendReport` (the only drop visible mid-run: our callbacks wait behind it on this thread). Logs
     * counts only.
     */
    private fun execSecret(secret: HidItem.Secret) {
        val r = SecretRun.dispatch(secret, link.onInput(secret, effectiveMac != null), ::exec) { SecretRun.run(it, keyLink) }
        if (r !is SecretResult.Refused) log("HID secret: sent ${r.sent}/${r.total}")
    }

    /** [KeyRun]'s view of the link (HID thread only). A failed send drops the link as [sendItem] does. */
    private val keyLink =
        object : KeyLink {
            override fun send(
                id: Int,
                report: ByteArray,
            ): Boolean {
                val h = hid
                val d = host
                if (h == null || d == null) {
                    // Defensive: unreachable while the run holds this thread (dispatch checked the link).
                    log("HID send failed (no host)")
                    return false
                }
                if (h.sendReport(d, id, report)) return true
                log("HID send failed (link down)")
                dropLink()
                HidHub.setNotice(HidHub.NOT_READY)
                syncState()
                return false
            }

            override fun sleep(ms: Long) = Thread.sleep(ms)
        }

    /** Runs every step of [item] without yielding (atomic items). */
    private fun sendItem(item: HidItem) {
        if (item is HidItem.Secret) {
            // Defensive: secrets come through execSecret only. Never expand one into steps.
            log("HID secret refused (wrong path)")
            return item.finish(SecretResult.Refused(item.size))
        }
        val h = hid
        val d = host
        if (h == null || d == null || link.phase != LinkController.Phase.Ready) {
            // Defensive: every reset goes through dropLink(), which leaves the link Down, so onInput refuses
            // here and never answers Send (no recursion). Nothing is queued.
            return exec(link.onInput(item, effectiveMac != null))
        }
        for (step in item.steps()) {
            when (step) {
                is HidStep.Report -> {
                    if (!h.sendReport(d, step.id, step.bytes)) {
                        log("HID send failed (link down)")
                        dropLink()
                        HidHub.setNotice(HidHub.NOT_READY)
                        syncState()
                        return
                    }
                }
                is HidStep.Sleep -> Thread.sleep(step.ms)
            }
        }
    }

    private fun teardown() {
        hid?.let { h ->
            h.unregisterApp()
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, h)
        }
        dropLink(proxyGone = true)
        // Detached by now (onDestroy). A Connect right after a Disconnect can start a new service before this
        // teardown runs: Unregistered is reported only when no service owns the state.
        HidHub.setStateIfNoService(HidState.Unregistered)
        log("HID unregistered and proxy closed")
    }

    /**
     * The one "link gone" reset (WP3 review: DROPLINK-HELPER): no host, the link Down (so input is refused,
     * never sent), and with [proxyGone] no proxy or registration either. Every reset path calls it.
     */
    private fun dropLink(proxyGone: Boolean = false) {
        host = null
        link.onDisconnected()
        if (proxyGone) {
            hid = null
            registered = false
        }
    }

    private fun isPaired(device: BluetoothDevice) = device.address.equals(effectiveMac, ignoreCase = true)

    private fun isComputer(device: BluetoothDevice) = device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER

    private fun hostClass(device: BluetoothDevice): String =
        when (device.bluetoothClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.COMPUTER -> "computer"
            null -> "unknown"
            else -> "major=0x%04x".format(device.bluetoothClass?.majorDeviceClass)
        }

    private fun stateName(s: Int) =
        when (s) {
            BluetoothProfile.STATE_CONNECTED -> "connected"
            BluetoothProfile.STATE_CONNECTING -> "connecting"
            BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
            BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
            else -> "state$s"
        }

    /** Write the shared state, only while this instance owns it (WP3 review: HIDHUB-STATE-OWNER-CHECK). */
    private fun setState(s: HidState) {
        if (!HidHub.isAttached(this)) return
        if (HidHub.state.value != s) log("HID state $s")
        HidHub.setState(this, s)
    }

    private fun log(line: String) {
        Log.i(AppInfo.LOG_TAG, line)
    }

    companion object {
        private const val CHANNEL = "hid"
        private const val NOTIFICATION_ID = 1
        private const val BIND_TIMEOUT_MS = 5_000L
        private const val MIN_IDLE_CHECK_MS = 1_000L
        const val ACTION_DISCONNECT = "com.claudesk.companion.action.HID_DISCONNECT"

        /** Start the service (call from the foreground UI, after BLUETOOTH_CONNECT is granted). */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, HidService::class.java))
        }
    }
}
