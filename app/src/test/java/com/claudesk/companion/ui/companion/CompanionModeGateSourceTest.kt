package com.claudesk.companion.ui.companion

import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * M5 WP6 Phase 3 codify (P3.verify-human.1, operator: "the down arrow button is not enabled. must connect bluetooth
 * first?"): the typing and arrow rows passed the HID-ready flag to every key, so link keys stayed off without
 * Bluetooth, and the HID dry run hid it from every driver. Every Companion key and tile must take its own
 * `enabled(key)` rule. This pins the code's shape, not its behaviour (CompanionGateTest and the driver's carrier check
 * in drive-companion-link.sh `keys` do that), so a harmless rename can trip it; the bare HID flag (`enabled`) may only reach the HID-only controls (Dictate, the scroll strip).
 */
class CompanionModeGateSourceTest {
    private val src = File("src/main/java/com/claudesk/companion/ui/companion/CompanionMode.kt").readText()

    @Test
    fun `no key or tile is gated on the bare HID flag`() {
        val bare = Regex("""\b(Key|Tile)\([^\n]*?,\s*enabled\s*,\s*press""").findAll(src).map { it.value }.toList()
        assertTrue(bare.isEmpty(), "keys/tiles gated on the HID flag: $bare")
    }

    @Test
    fun `the rows get the per-key rule, and only Dictate and the strip get the HID flag`() {
        assertTrue("TypingKeys(keyEnabled, press)" in src && "ArrowKeys(keyEnabled, press)" in src)
        assertTrue("PhraseKeys(keyEnabled, press)" in src && "ClaudeskLine(keyEnabled, ctx" in src)
        val hidUses = Regex("""\b(\w+)\(enabled,""").findAll(src).map { it.groupValues[1] }.toSet()
        // `pointerInput(enabled, …)` inside `keyInput` is a Compose restart key on that key's own per-key parameter.
        assertTrue(hidUses.all { it in setOf("ScrollStrip", "DictateSendKey", "pointerInput") }, "the HID flag reaches: $hidUses")
    }

    @Test
    fun `Clear's guard reads the workspace at the tap, not the one its key was first drawn with`() {
        // A key's gesture keeps its first callback while it stays enabled, so a plain ctx.center went stale on a switch
        // between two workspaces that both offer Clear, and a second tap cleared without "Clear?" (M5 WP7 verify-self).
        val line = src.substringAfter("private fun ClaudeskLine(").substringBefore("\n}\n")
        assertTrue("val center by rememberUpdatedState(ctx.center)" in line)
        val clear = line.substringAfter("val clear: ").substringBefore("\n    Row(")
        assertTrue("confirms(center, now)" in clear && "ctx." !in clear, clear)
    }
}
