package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * The scanner port (WP5 Phase 3, the planned fake): a scanned code goes to pairing, and nothing else does. The pairing
 * it starts is [LinkEngine.pairUri]'s, covered by `LinkHubTest` (invalid payloads included); Google's scanner itself
 * is checked on the phone (`probes/m5wp5/drive-panel.sh`) and in the operator's real scan.
 */
class QrScannerTest {
    private fun fake(r: ScanResult) = QrScanner { it(r) }

    @Test
    fun `a scanned code goes to pairing exactly once, as read`() {
        val paired = mutableListOf<String>()
        fake(ScanResult.Scanned("claudesk-companion://pair?v=1")).scanToPair { paired += it }
        assertEquals(listOf("claudesk-companion://pair?v=1"), paired)
    }

    @Test
    fun `a cancel or a failure starts no pairing`() {
        val paired = mutableListOf<String>()
        for (r in listOf(ScanResult.Cancelled, ScanResult.Failed("scan:ApiException"))) fake(r).scanToPair { paired += it }
        assertEquals(emptyList(), paired)
    }

    @Test
    fun `only the latest scan may report, a late callback from an earlier scan is stale`() {
        val seq = ScanSequence()
        val first = seq.begin()
        assertEquals(true, seq.isCurrent(first))
        val second = seq.begin() // the first scanner was left open by a relaunch; Play services cancels it now
        assertEquals(false, seq.isCurrent(first), "scan $first's late cancel must not reset scan $second")
        assertEquals(true, seq.isCurrent(second))
    }

    @Test
    fun `whatever was scanned is handed on, so a non-pairing QR ends as invalid in the flow, not here`() {
        val paired = mutableListOf<String>()
        fake(ScanResult.Scanned("https://example.com")).scanToPair { paired += it }
        assertEquals(listOf("https://example.com"), paired)
    }
}
