package com.claudesk.companion.ui.companion

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * M5 WP6 Phase 3 codify (P3.verify-human.1, operator: "the down arrow button is not enabled. must connect bluetooth
 * first?"): the typing and arrow rows passed the HID-ready flag to every key, so link keys stayed off without
 * Bluetooth, and the HID dry run hid it from every driver. Every Companion key and tile must take its own
 * `enabled(key)` rule. This pins the code's shape, not its behaviour (CompanionGateTest and the driver's carrier check
 * in drive-companion-link.sh `keys` do that), so a harmless rename can trip it; the bare HID flag (`enabled`) may only reach Dictate (HID until M5 WP8 Phase 2).
 */
class CompanionModeGateSourceTest {
    private val src = File("src/main/java/com/claudesk/companion/ui/companion/CompanionMode.kt").readText()

    @Test
    fun `no key or tile is gated on the bare HID flag`() {
        val bare = Regex("""\b(Key|Tile)\([^\n]*?,\s*enabled\s*,\s*press""").findAll(src).map { it.value }.toList()
        assertTrue(bare.isEmpty(), "keys/tiles gated on the HID flag: $bare")
    }

    @Test
    fun `the rows get the per-key rule, and only Dictate gets the HID flag`() {
        assertTrue("TypingKeys(keyEnabled, press)" in src && "ArrowKeys(keyEnabled, press)" in src)
        assertTrue("ScrollColumn(controller.scrollEnabled(linkUp, ctx), controller" in src)
        assertTrue("PhraseKeys(keyEnabled, press)" in src && "ClaudeskLine(keyEnabled, ctx" in src)
        // Only the screen's own body: in the smaller composables, `enabled` is that control's own parameter.
        val body = src.substringAfter("\nfun CompanionMode(").substringBefore("\n}\n")
        val hidUses = Regex("""\b(\w+)\(enabled,""").findAll(body).map { it.groupValues[1] }.toList()
        assertEquals(listOf("DictateSendKey"), hidUses, "the HID flag reaches")
    }
}
