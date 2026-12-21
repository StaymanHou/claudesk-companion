package com.claudesk.companion.link

/**
 * What the strip's local-network Allow does with the system's answer (pure; `LocalNetworkAskTest`; WP5 Phase 1,
 * review MAJOR SURFACE-2026-12-19-QUALITY-LOCAL-NETWORK-ALLOW-NO-SETTINGS-FALLBACK). It mirrors the HID Allow: once
 * Android stops showing the dialog (two denials, or a user-fixed denial, so no rationale is due), a tap on Allow can
 * only get its answer from the app's settings page, so that page opens.
 */
object LocalNetworkAsk {
    enum class Outcome {
        /** Granted: reconnect with both legs. */
        Reconnect,

        /** Denied while the dialog can still be shown next time: keep the notice and Allow. */
        KeepNotice,

        /** Denied and the dialog won't show again: open the app's settings page. */
        OpenSettings,
    }

    fun afterResult(
        granted: Boolean,
        /** `shouldShowRequestPermissionRationale` after the answer: false once the system stops asking. */
        rationaleDue: Boolean,
    ): Outcome =
        when {
            granted -> Outcome.Reconnect
            rationaleDue -> Outcome.KeepNotice
            else -> Outcome.OpenSettings
        }
}
