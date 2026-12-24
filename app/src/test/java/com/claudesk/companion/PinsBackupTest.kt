package com.claudesk.companion

import com.claudesk.companion.link.HostPort
import com.claudesk.companion.link.LinkPins
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The drivers' save/restore of the operator's real pairing (M5 WP6 Phase 3 codify). */
class PinsBackupTest {
    private val fp = "ab".repeat(32)

    @Test
    fun `pins round-trip as a seed payload, with either address alone`() {
        val both = LinkPins(HostPort("100.64.0.1", 47824), HostPort("192.0.2.5", 47824), fp, "dev")
        val p = PinsBackup.parse(PinsBackup.format(both))
        assertEquals(both.tailnet, p?.tailnet)
        assertEquals(both.lan, p?.lan)
        assertEquals(fp, p?.fingerprint)
        assertNull(p?.code, "a restore is a seed, never a pairing")
        val wifiOnly = PinsBackup.parse(PinsBackup.format(LinkPins(null, HostPort("192.0.2.5", 1), fp, null)))
        assertNull(wifiOnly?.tailnet)
        assertEquals(HostPort("192.0.2.5", 1), wifiOnly?.lan)
    }

    @Test
    fun `the Mac's name comes back too, so the look-up still works after a driver's run`() {
        val pins = LinkPins(null, HostPort("192.0.2.5", 1), fp, null, macName = "test-mac.local")
        assertEquals("test-mac.local", PinsBackup.macName(PinsBackup.format(pins)))
        assertNull(PinsBackup.macName(PinsBackup.format(pins.copy(macName = null))))
        assertNull(PinsBackup.macName(PinsBackup.format(null)))
    }

    @Test
    fun `a backup that exists is never overwritten (review MAJOR)`(
        @TempDir dir: File,
    ) {
        val f = File(dir, "pins-backup")
        val real = LinkPins(HostPort("100.64.0.1", 47824), null, fp, "dev")
        assertTrue(PinsBackup.saveTo(f, real, null))
        assertFalse(
            PinsBackup.saveTo(f, LinkPins(HostPort("192.0.2.9", 1), null, "cd".repeat(32), null), setOf("cd".repeat(32))),
            "the stand-in's pins",
        )
        assertFalse(PinsBackup.saveTo(f, null, emptySet()))
        assertEquals(fp, PinsBackup.parse(f.readText())?.fingerprint)
    }

    @Test
    fun `a real pairing since the failed restore replaces the leftover backup`(
        @TempDir dir: File,
    ) {
        val f = File(dir, "pins-backup")
        PinsBackup.saveTo(f, LinkPins(HostPort("100.64.0.1", 47824), null, fp, "dev"), null)
        val rePaired = LinkPins(HostPort("100.64.0.1", 47824), null, "ef".repeat(32), "dev")
        assertFalse(PinsBackup.saveTo(f, rePaired, null), "no record of the debug pins: can't tell, so kept")
        assertTrue(PinsBackup.saveTo(f, rePaired, setOf("cd".repeat(32))))
        assertEquals("ef".repeat(32), PinsBackup.parse(f.readText())?.fingerprint)
    }

    @Test
    fun `not paired, or an unreadable backup, restores as not paired`() {
        assertNull(PinsBackup.parse(PinsBackup.format(null)))
        assertNull(PinsBackup.parse(""))
        assertNull(PinsBackup.parse("tailnet=\nlan=\nfp=$fp\n"))
        assertNull(PinsBackup.parse("tailnet=100.64.0.1:1\nfp=\n"))
    }
}
