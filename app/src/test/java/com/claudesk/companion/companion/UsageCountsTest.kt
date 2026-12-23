package com.claudesk.companion.companion

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UsageCountsTest {
    @Test
    fun `plus counts one press and leaves the others`() {
        val u = UsageCounts() + "agent2" + "agent2" + "tokA"
        assertEquals(2, u.count("agent2"))
        assertEquals(1, u.count("tokA"))
        assertEquals(0, u.count("esc"))
        assertEquals(3, u.total())
    }

    @Test
    fun `every name is listed, zeros included, in screen order`() {
        val rows = UsageCounts(mapOf("send" to 4)).rows()
        assertEquals(UsageNames.all(), rows.map { it.first })
        assertEquals(4, rows.single { it.first == "send" }.second)
        assertTrue(rows.filter { it.first != "send" }.all { it.second == 0 })
    }

    @Test
    fun `the screen order is the shortcut row, tiles, Claudesk line, typing keys, replies, arrows as laid out, Dictate, sends`() {
        assertEquals(
            listOf("esc", "cmdTab", "cmdSpace", "missionControl", "cmdC", "cmdV", "cmdZ") + (1..9).map { "agent$it" } + "newWorkspace" +
                listOf("focusClaudesk", "clear", "restore") +
                listOf("tok1", "tok2", "tok3", "tok4", "tok5", "tokA", "tokB", "tokC", "enter") + (1..8).map { "phrase$it" } +
                listOf("left", "up", "down", "right", "dictate", "send", "dictateSend", "sendShort"),
            UsageNames.all(scrollStrip = false),
        )
    }

    @Test
    fun `every Companion key has a row, and the names are unique`() {
        val names = UsageNames.all(scrollStrip = true)
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.containsAll(CompanionKey.entries.map { it.usageName }))
    }

    @Test
    fun `scroll is listed only while the strip is on (off until M5)`() {
        assertTrue(UsageNames.SCROLL in UsageNames.all(scrollStrip = true))
        assertFalse(UsageNames.SCROLL in UsageNames.all(scrollStrip = false))
        assertEquals(UsageNames.all(), UsageNames.all(CompanionTuning.SCROLL_STRIP))
    }

    @Test
    fun `the two sheet columns split the list without losing a name`() {
        assertEquals(UsageNames.all(), UsageNames.top() + UsageNames.bottom())
        assertEquals(20, UsageNames.top().size) // + clear, restore (M5 WP7)
        assertEquals(25, UsageNames.bottom(scrollStrip = false).size)
    }

    @Test
    fun `the sheet shows a short reply by its words, every other key by its name`() {
        assertEquals("all good", UsageNames.label("phrase2"))
        assertEquals("clear", UsageNames.label("clear"))
    }

    @Test
    fun `the Copy text is one name-count line per key, in order, zeros included`() {
        val names = listOf("agent1", "agent2", "send")
        assertEquals("agent1 0\nagent2 3\nsend 1", UsageCounts(mapOf("agent2" to 3, "send" to 1, "other" to 9)).copyText(names))
        assertEquals(UsageNames.all().size, UsageCounts().copyText().lines().size)
    }
}
