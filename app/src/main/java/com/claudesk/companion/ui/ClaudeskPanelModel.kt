package com.claudesk.companion.ui

import com.claudesk.companion.link.LinkState
import com.claudesk.companion.link.PairFailure
import com.claudesk.companion.link.PairingFlow
import com.claudesk.companion.link.PairingState
import com.claudesk.companion.link.QrScan
import com.claudesk.companion.link.RefuseReason
import com.claudesk.companion.link.ScanState

/** The Claudesk panel's buttons (WP5 Phase 3, D-a). */
enum class PanelAction(
    val label: String,
) {
    Pair("Pair with Claudesk"),
    PairAgain("Pair again"),
    Cancel("Cancel"),
    Unpair("Unpair"),

    /** Claudesk can't be reached on Wi-Fi: scan its code for the address (or to pair again). Wi-Fi is retried meanwhile. */
    ScanCode("Scan code"),

    /** … or switch to the tailnet until the network changes. */
    UseTailnet("Use tailnet"),

    /** A Wi-Fi-only code ended as [PairFailure.LocalNetwork]: ask for `ACCESS_LOCAL_NETWORK`, then scan again. */
    AllowLocalNetwork("Allow local network access"),
}

data class ClaudeskPanelView(
    /** Where the pairing stands: never an address, a name or a fingerprint. */
    val status: String,
    /** The pairing's or the scanner's step, or how it ended; null when there's nothing to say. */
    val step: String?,
    val actions: List<PanelAction>,
    /** How to start a pairing on the Mac (shown while not paired). */
    val hint: String?,
)

/**
 * What the Claudesk panel shows (pure; `ClaudeskPanelModelTest`). [paired] is whether pins are stored (`LinkHub.paired`,
 * never inferred from [link]: a first pairing reads `Connecting` with no pins, WP5 review MAJOR). [identity] is the live
 * `hello.identity` (` (dev build)` when `dev`). Pairing in progress offers only Cancel; paired offers Pair again and
 * Unpair (each confirms first in the panel, D-f/D-g); not paired offers Pair; a Wi-Fi-only code that needs the
 * local-network grant offers Allow first. While Claudesk can't be reached the ways to reach it come first (M8 WP2: the
 * strip has room for Retry Wi-Fi only).
 */
fun claudeskPanelView(
    paired: Boolean,
    link: LinkState,
    pairing: PairingState,
    identity: String?,
    scan: ScanState,
): ClaudeskPanelView {
    val busy = pairing is PairingState.Connecting || pairing == PairingState.AwaitingConfirm
    val needsGrant = pairing == PairingState.Ended.Failed(PairFailure.LocalNetwork)
    val status =
        when {
            !paired -> PANEL_NOT_PAIRED
            link == LinkState.Refused(RefuseReason.PairAgain) -> PANEL_PAIR_AGAIN
            else -> PANEL_PAIRED + if (identity == DEV_IDENTITY) DEV_SUFFIX else ""
        }
    val step =
        when {
            scan == ScanState.Preparing -> QrScan.PREPARING
            scan is ScanState.Failed -> QrScan.FAILED
            else ->
                when (pairing) {
                    PairingState.Idle -> null
                    is PairingState.Connecting -> STEP_CONNECTING
                    PairingState.AwaitingConfirm -> STEP_CONFIRM
                    PairingState.Ended.Paired -> STEP_PAIRED
                    PairingState.Ended.AddressUpdated -> STEP_ADDRESS
                    PairingState.Ended.Cancelled -> STEP_CANCELLED
                    PairingState.Ended.NowAllowed -> STEP_ALLOWED
                    is PairingState.Ended.Failed -> PairingFlow.message(pairing.failure)
                }
        }
    val actions =
        when {
            busy -> listOf(PanelAction.Cancel)
            needsGrant && !paired -> listOf(PanelAction.AllowLocalNetwork, PanelAction.Pair)
            needsGrant -> listOf(PanelAction.AllowLocalNetwork, PanelAction.PairAgain, PanelAction.Unpair)
            !paired -> listOf(PanelAction.Pair)
            link is LinkState.AskLeg && !link.tailnetFailed ->
                listOfNotNull(
                    PanelAction.ScanCode,
                    PanelAction.UseTailnet.takeIf { link.canUseTailnet },
                    PanelAction.PairAgain,
                    PanelAction.Unpair,
                )
            else -> listOf(PanelAction.PairAgain, PanelAction.Unpair)
        }
    val hint =
        when {
            busy -> null
            !paired -> PANEL_HINT
            link is LinkState.AskLeg -> if (link.tailnetFailed) PANEL_TAILNET_HINT else PANEL_SCAN_HINT
            else -> null
        }
    return ClaudeskPanelView(status, step, actions, hint)
}

const val PANEL_TITLE = "Claudesk"
const val PANEL_NOT_PAIRED = "Not paired with Claudesk"
const val PANEL_PAIRED = "Paired with Claudesk"
const val PANEL_PAIR_AGAIN = "Claudesk no longer accepts this phone: pair again"
const val PANEL_HINT = "On the Mac, open Pair Phone in Claudesk (⌘⇧M), then tap Pair with Claudesk and scan its code."
const val PANEL_SCAN_HINT =
    "To connect with a code: on the Mac, open Pair Phone in Claudesk (⌘⇧M) and scan it. If no code shows there, " +
        "click Show address code."
const val PANEL_TAILNET_HINT = "The tailnet didn't answer. Is Tailscale on, on this phone and on the Mac?"
const val STEP_CONNECTING = "Connecting to Claudesk…"
const val STEP_CONFIRM = "Click Pair on the Mac to finish."
const val STEP_ALLOWED = "Allowed. Scan the code again."
const val STEP_PAIRED = "Paired."
const val STEP_ADDRESS = "Got the Mac's address. Connecting…"
const val STEP_CANCELLED = "Pairing cancelled."
const val UNPAIR_TITLE = "Unpair from Claudesk?"
const val UNPAIR_BODY =
    "Companion stops talking to Claudesk until you pair again with a new code from the Mac. " +
        "Claudesk forgets this phone too."
const val PAIR_AGAIN_TITLE = "Pair again?"
const val PAIR_AGAIN_BODY =
    "On the Mac, open Pair Phone in Claudesk (⌘⇧M) and scan its code. Show address code only reconnects " +
        "this phone. To pair from scratch, click Unpair there first; this phone keeps its old pairing until the Mac " +
        "confirms the new one."
