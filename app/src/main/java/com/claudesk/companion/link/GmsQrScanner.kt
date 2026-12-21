package com.claudesk.companion.link

import android.app.Activity
import android.util.Log
import com.claudesk.companion.AppInfo
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * Google's code scanner (WP1-probed: no `CAMERA`, Play services draws the camera UI; its `datatransport` telemetry was
 * accepted by the operator). QR only. If its module isn't on the phone yet, [QrScan] reads Preparing ("Getting the
 * scanner ready…") while `installModules` runs, then the scanner opens. Logs carry states and the payload's length
 * only, never the payload.
 */
class GmsQrScanner(
    private val activity: Activity,
) : QrScanner {
    private fun client() =
        GmsBarcodeScanning.getClient(
            activity,
            GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
        )

    override fun scan(onResult: (ScanResult) -> Unit) {
        val n = SCANS.begin()
        val modules = ModuleInstall.getClient(activity)
        modules
            .areModulesAvailable(client())
            .addOnSuccessListener { r ->
                if (r.areModulesAvailable()) {
                    open(n, onResult)
                } else {
                    log("pair: scanner module=missing")
                    QrScan.set(ScanState.Preparing)
                    modules
                        .installModules(ModuleInstallRequest.newBuilder().addApi(client()).build())
                        .addOnSuccessListener {
                            log("pair: scanner module=installed")
                            open(n, onResult)
                        }.addOnFailureListener { e -> fail(onResult, "install:${e.javaClass.simpleName}") }
                }
            }.addOnFailureListener { e -> fail(onResult, "check:${e.javaClass.simpleName}") }
    }

    private fun open(
        n: Int,
        onResult: (ScanResult) -> Unit,
    ) {
        QrScan.set(ScanState.Open)
        log("pair: scanner opened scan=$n")
        client()
            .startScan()
            .addOnSuccessListener { b ->
                if (stale(n, "scanned")) return@addOnSuccessListener
                QrScan.set(ScanState.Idle)
                val text = b.rawValue ?: ""
                log("pair: scanned scan=$n bytes=${text.length}")
                onResult(ScanResult.Scanned(text))
            }.addOnCanceledListener {
                if (stale(n, "cancelled")) return@addOnCanceledListener
                QrScan.set(ScanState.Idle)
                log("pair: scan cancelled scan=$n")
                onResult(ScanResult.Cancelled)
            }.addOnFailureListener { e -> if (!stale(n, "failed")) fail(onResult, "scan:${e.javaClass.simpleName}") }
    }

    /**
     * A callback from an earlier scan (WP5 Phase 3 F9b): a scanner left open by a relaunch is cancelled by Play services
     * only when the next scan starts, and that late "cancelled" must not reset the state of the scan now open.
     */
    private fun stale(
        n: Int,
        what: String,
    ): Boolean {
        if (SCANS.isCurrent(n)) return false
        log("pair: stale scan result ignored scan=$n what=$what")
        return true
    }

    private fun fail(
        onResult: (ScanResult) -> Unit,
        why: String,
    ) {
        QrScan.set(ScanState.Failed(why))
        log("pair: scanner failed why=$why")
        onResult(ScanResult.Failed(why))
    }

    private fun log(s: String) = Log.i(AppInfo.LOG_TAG, s)

    private companion object {
        /** Numbers each scan in the log, so a late callback from an earlier scan can't pass as this one's. */
        val SCANS = ScanSequence()
    }
}
