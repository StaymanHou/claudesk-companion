package com.claudesk.companion.probe

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.Executor

/**
 * WBS 4.4: Bluetooth HID from our own code (WP1 used an off-the-shelf app).
 *
 *   probe=bt-enable               switch Bluetooth on (API ≤ 32, test phone)
 *   probe=hid-register            profile proxy + registerApp (keyboard + mouse descriptor)
 *   probe=hid-connect mac=<addr>  connect to that bonded host (or the only bonded computer)
 *   probe=hid-type text=<ascii>   type ASCII text
 *   probe=hid-chord chord=<name>  cmd-shift-o | cmd-enter | enter
 *
 * Every report goes through one serialized queue thread, key down then key up, so a
 * held modifier can never leak between chords (CLAUDE.md "one serialized HID report queue").
 * Bluetooth device names and addresses are never logged (repo hygiene); a host is only
 * described by its device class.
 */
@SuppressLint("MissingPermission") // BLUETOOTH(+ADMIN) on API ≤ 30, BLUETOOTH_CONNECT granted over adb on 31+.
class HidProbe(
    private val context: Context,
) {
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val queueThread = HandlerThread("hid-reports").apply { start() }
    private val queue = Handler(queueThread.looper)
    private val executor = Executor { queue.post(it) }
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var registered = false

    /** `probe=bt-enable` (test phone only): API ≤ 32 lets an app with BLUETOOTH_ADMIN switch BT on without a dialog. */
    fun enableBluetooth() {
        val a = adapter ?: return ProbeLog.result("bt-enable", "result" to "no-adapter")
        if (a.isEnabled) return ProbeLog.result("bt-enable", "result" to "already-on")
        @Suppress("DEPRECATION")
        ProbeLog.result("bt-enable", "requested" to a.enable())
    }

    fun register() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            ProbeLog.result("hid-register", "result" to "bluetooth-off")
            return
        }
        if (hid != null) {
            ProbeLog.result("hid-register", "proxy" to "connected", "registered" to registered, "note" to "already")
            return
        }
        val ok =
            a.getProfileProxy(
                context,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(
                        profile: Int,
                        proxy: BluetoothProfile,
                    ) {
                        val h = proxy as BluetoothHidDevice
                        hid = h
                        val reg =
                            try {
                                h.registerApp(sdp(), null, null, executor, callback)
                            } catch (e: SecurityException) {
                                ProbeLog.result("hid-register", "proxy" to "connected", "registerApp" to "SecurityException", "msg" to e.message)
                                return
                            }
                        ProbeLog.result("hid-register", "proxy" to "connected", "registerApp" to reg)
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        hid = null
                        registered = false
                        ProbeLog.result("hid-register", "proxy" to "disconnected")
                    }
                },
                BluetoothProfile.HID_DEVICE,
            )
        if (!ok) {
            ProbeLog.result("hid-register", "proxy" to "getProfileProxy-false")
            return
        }
        // getProfileProxy returns true even when the stack has no HID Device service (the
        // OnePlus 3 logs "Could not bind to Bluetooth HID Device Service" and never calls back),
        // so silence after a few seconds is the result.
        queue.postDelayed({ if (hid == null) ProbeLog.result("hid-register", "proxy" to "bind-timeout", "hint" to "no_HidDeviceService_in_this_BT_stack") }, BIND_TIMEOUT_MS)
    }

    private val callback =
        object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(
                pluggedDevice: BluetoothDevice?,
                registered: Boolean,
            ) {
                this@HidProbe.registered = registered
                if (pluggedDevice != null) host = pluggedDevice
                ProbeLog.result(
                    "hid-register",
                    "appStatus" to if (registered) "registered" else "unregistered",
                    "plugged" to (pluggedDevice?.let { deviceClass(it) } ?: "none"),
                )
            }

            override fun onConnectionStateChanged(
                device: BluetoothDevice,
                state: Int,
            ) {
                if (state == BluetoothProfile.STATE_CONNECTED) host = device
                ProbeLog.result("hid-conn", "state" to stateName(state), "host" to deviceClass(device))
            }
        }

    /** Connect to the bonded host whose address is given, else the only bonded computer. */
    fun connect(addr: String?) {
        val h = hid ?: return ProbeLog.result("hid-connect", "result" to "not-registered")
        val bonded = adapter?.bondedDevices.orEmpty()
        val target =
            if (addr != null) {
                bonded.firstOrNull { it.address.equals(addr, ignoreCase = true) }
            } else {
                bonded.filter { it.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.COMPUTER }.singleOrNull()
            }
        if (target == null) {
            ProbeLog.result("hid-connect", "result" to "no-target", "bondedComputers" to bonded.count { it.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.COMPUTER })
            return
        }
        ProbeLog.result("hid-connect", "connect" to h.connect(target), "host" to deviceClass(target))
    }

    fun type(text: String) {
        val h = hid
        val d = connectedHost()
        if (h == null || d == null) return ProbeLog.result("hid-type", "result" to "not-connected")
        val untypable = text.filter { KEYS[it] == null }
        queue.post {
            var sent = 0
            for (c in text) {
                val (mod, key) = KEYS[c] ?: continue
                if (press(h, d, mod, key)) sent++
            }
            ProbeLog.result("hid-type", "sent" to sent, "of" to text.length, "untypable" to untypable.ifEmpty { "none" }, "connected" to true)
        }
    }

    fun chord(name: String) {
        val h = hid
        val d = connectedHost()
        if (h == null || d == null) return ProbeLog.result("hid-chord", "chord" to name, "result" to "not-connected")
        val (mod, key) = CHORDS[name] ?: return ProbeLog.result("hid-chord", "chord" to name, "result" to "unknown-chord")
        queue.post { ProbeLog.result("hid-chord", "chord" to name, "sent" to press(h, d, mod, key)) }
    }

    fun release() {
        hid?.let {
            it.unregisterApp()
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it)
        }
        hid = null
        queueThread.quitSafely()
    }

    private fun connectedHost(): BluetoothDevice? =
        hid?.connectedDevices?.firstOrNull() ?: host?.takeIf { hid?.getConnectionState(it) == BluetoothProfile.STATE_CONNECTED }

    /** Runs on the queue thread: key down, pause, all keys up, pause. */
    private fun press(
        h: BluetoothHidDevice,
        d: BluetoothDevice,
        mod: Int,
        key: Int,
    ): Boolean {
        val down = h.sendReport(d, KEYBOARD_ID, byteArrayOf(mod.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0))
        Thread.sleep(KEY_GAP_MS)
        val up = h.sendReport(d, KEYBOARD_ID, ByteArray(KEYBOARD_REPORT_BYTES))
        Thread.sleep(KEY_GAP_MS)
        return down && up
    }

    private fun sdp() =
        BluetoothHidDeviceAppSdpSettings(
            "Companion probe",
            "WP4 HID probe",
            "Claudesk Companion",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            DESCRIPTOR,
        )

    private fun deviceClass(d: BluetoothDevice): String = "major=0x%04x".format(d.bluetoothClass?.majorDeviceClass ?: 0)

    private fun stateName(s: Int) =
        when (s) {
            BluetoothProfile.STATE_CONNECTED -> "connected"
            BluetoothProfile.STATE_CONNECTING -> "connecting"
            BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
            BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
            else -> "state$s"
        }

    companion object {
        private const val KEYBOARD_ID = 1
        private const val KEYBOARD_REPORT_BYTES = 8
        private const val KEY_GAP_MS = 12L
        private const val BIND_TIMEOUT_MS = 5000L
        private const val SHIFT = 0x02
        private const val GUI = 0x08 // left ⌘

        /** Keyboard (report 1: modifiers, reserved, 6 keys) + mouse (report 2: 3 buttons, X, Y, wheel). */
        @Suppress("ktlint:standard:argument-list-wrapping")
        val DESCRIPTOR: ByteArray =
            intArrayOf(
                0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
                0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
                0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
                0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
                0xC0,
                0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x02, 0x09, 0x01, 0xA1, 0x00,
                0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
                0x95, 0x01, 0x75, 0x05, 0x81, 0x03,
                0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
                0xC0, 0xC0,
            ).map { it.toByte() }.toByteArray()

        /** ASCII → (modifiers, HID usage) for a US layout; probe-only, the product gets a tested KeyMapper. */
        private val KEYS: Map<Char, Pair<Int, Int>> =
            buildMap {
                for (c in 'a'..'z') put(c, 0 to 0x04 + (c - 'a'))
                for (c in 'A'..'Z') put(c, SHIFT to 0x04 + (c - 'A'))
                for (c in '1'..'9') put(c, 0 to 0x1E + (c - '1'))
                put('0', 0 to 0x27)
                put(' ', 0 to 0x2C)
                put('\n', 0 to 0x28)
                put('-', 0 to 0x2D)
                put('.', 0 to 0x37)
                put(',', 0 to 0x36)
                put('/', 0 to 0x38)
            }

        private val CHORDS: Map<String, Pair<Int, Int>> =
            mapOf(
                "cmd-shift-o" to ((GUI or SHIFT) to 0x12),
                "cmd-enter" to (GUI to 0x28),
                "enter" to (0 to 0x28),
            )
    }
}
