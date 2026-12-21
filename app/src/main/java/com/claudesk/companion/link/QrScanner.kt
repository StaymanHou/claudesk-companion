package com.claudesk.companion.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Scanning a pairing QR (WP5 Phase 3, WBS 5.2): a port, so the panel's logic is tested with a fake; production is
 * [GmsQrScanner] (Google's code scanner, which runs in Play services: no `CAMERA` permission, WP1).
 */
fun interface QrScanner {
    /** Opens the scanner; [onResult] gets exactly one result. */
    fun scan(onResult: (ScanResult) -> Unit)
}

/** Scan, then pair with what was read (the strip's and the panel's Pair): a cancel or a failure starts nothing. */
fun QrScanner.scanToPair(pair: (String) -> Unit) =
    scan { r ->
        if (r is ScanResult.Scanned) pair(r.text)
    }

sealed interface ScanResult {
    /** A code was read. Its text is never logged (only its length): it carries a pairing code. */
    data class Scanned(
        val text: String,
    ) : ScanResult

    /** The operator closed the scanner. */
    data object Cancelled : ScanResult

    /** The scanner couldn't run (Play services, the module download). [why] is a class name or a short reason. */
    data class Failed(
        val why: String,
    ) : ScanResult
}

/** What the panel shows about the scanner itself, beside the pairing's own state. */
sealed interface ScanState {
    data object Idle : ScanState

    /** The scanner's module is being downloaded (its first use on a phone without it). */
    data object Preparing : ScanState

    data object Open : ScanState

    data class Failed(
        val why: String,
    ) : ScanState
}

/**
 * Which scan may still report (pure; `QrScannerTest`; WP5 Phase 3 F9b). A scanner left open by a clear-task relaunch
 * is cancelled by Play services only when the next scan starts, so its late "cancelled" arrives while a newer scan is
 * open: only the latest scan's callbacks count.
 */
class ScanSequence {
    private var latest = 0

    /** A new scan starts: its number. */
    @Synchronized
    fun begin(): Int = ++latest

    /** Whether scan [n]'s callback may still report. */
    @Synchronized
    fun isCurrent(n: Int): Boolean = n == latest
}

/** The one scan state (process-wide, like the hubs); the adapter writes it, the panel reads it. */
object QrScan {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    fun set(s: ScanState) {
        _state.value = s
    }

    const val PREPARING = "Getting the scanner ready…"
    const val FAILED = "The scanner couldn't start. Try Pair again."
}
