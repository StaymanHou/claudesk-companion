package com.claudesk.companion.link

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class LegFailureTest {
    @Test
    fun `protocol, pin and key failures refuse, network ones retry`() {
        assertEquals(
            mapOf(
                LegFailure.Network to null,
                LegFailure.LocalNetworkPermission to null,
                LegFailure.PinMismatch to RefuseReason.PairAgain,
                LegFailure.Protocol to RefuseReason.Protocol,
                LegFailure.KeyLocked to RefuseReason.KeyLocked,
            ),
            LegFailure.entries.associateWith { it.refusal },
        )
    }
}
