package com.claudesk.companion.linkprobe

import android.app.Activity
import android.os.SystemClock
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * M5 WP1 (probe build only): Google's code scanner, which runs inside Play services (no CAMERA permission).
 *
 *  - `scanner-module`: is the scanner module on the phone (`areModulesAvailable`)? If not, `installModules` and
 *    log its state changes and the elapsed ms. Nothing scans.
 *  - `scan`: open the scanner (QR only) and log `ok`, the ms from open to result and the payload's **length**,
 *    never the payload (it will carry a pairing code from WP5).
 */
class ScannerProbe(
    private val activity: Activity,
) {
    private fun scanner() =
        GmsBarcodeScanning.getClient(
            activity,
            GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
        )

    fun module(run: String) {
        val client = ModuleInstall.getClient(activity)
        val t0 = SystemClock.elapsedRealtime()
        client
            .areModulesAvailable(scanner())
            .addOnSuccessListener { r ->
                if (r.areModulesAvailable()) {
                    LinkProbeLog.result("scanner", "run" to run, "module" to "available", "ms" to SystemClock.elapsedRealtime() - t0)
                } else {
                    install(run, client, t0)
                }
            }.addOnFailureListener { e ->
                LinkProbeLog.result("scanner", "run" to run, "module" to "failed", "phase" to "check", "err" to e.javaClass.simpleName)
            }
    }

    private fun install(
        run: String,
        client: com.google.android.gms.common.moduleinstall.ModuleInstallClient,
        t0: Long,
    ) {
        LinkProbeLog.result("scanner", "run" to run, "module" to "missing", "ms" to SystemClock.elapsedRealtime() - t0)
        val listener =
            InstallStatusListener { u: ModuleInstallStatusUpdate ->
                LinkProbeLog.result("scanner", "run" to run, "install_state" to u.installState, "ms" to SystemClock.elapsedRealtime() - t0)
                if (u.installState == ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED) {
                    LinkProbeLog.result("scanner", "run" to run, "module" to "installed", "ms" to SystemClock.elapsedRealtime() - t0)
                }
            }
        val req =
            ModuleInstallRequest
                .newBuilder()
                .addApi(scanner())
                .setListener(listener)
                .build()
        client
            .installModules(req)
            .addOnSuccessListener { r ->
                if (r.areModulesAlreadyInstalled()) {
                    LinkProbeLog.result(
                        "scanner",
                        "run" to run,
                        "module" to "installed",
                        "already" to true,
                        "ms" to SystemClock.elapsedRealtime() - t0,
                    )
                }
            }.addOnFailureListener { e ->
                LinkProbeLog.result("scanner", "run" to run, "module" to "failed", "phase" to "install", "err" to e.javaClass.simpleName)
            }
    }

    fun scan(run: String) {
        val t0 = SystemClock.elapsedRealtime()
        LinkProbeLog.result("scan", "run" to run, "start" to 1)
        scanner()
            .startScan()
            .addOnSuccessListener { b ->
                LinkProbeLog.result(
                    "scan",
                    "run" to run,
                    "ok" to true,
                    "ms" to SystemClock.elapsedRealtime() - t0,
                    "len" to (b.rawValue?.length ?: 0),
                )
            }.addOnCanceledListener {
                LinkProbeLog.result(
                    "scan",
                    "run" to run,
                    "ok" to false,
                    "reason" to "cancelled",
                    "ms" to SystemClock.elapsedRealtime() - t0,
                )
            }.addOnFailureListener { e ->
                LinkProbeLog.result(
                    "scan",
                    "run" to run,
                    "ok" to false,
                    "err" to e.javaClass.simpleName,
                    "ms" to SystemClock.elapsedRealtime() - t0,
                )
            }
    }
}
