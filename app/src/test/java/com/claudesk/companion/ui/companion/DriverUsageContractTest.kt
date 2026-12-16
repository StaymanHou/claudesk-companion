package com.claudesk.companion.ui.companion

import com.claudesk.companion.companion.UsageCounts
import com.claudesk.companion.companion.UsageNames
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Usage sheet's labels are a contract with the device driver (`probes/m4wp3/drive-companion.sh usage` and
 * `usage_counts.py`): it opens ⋯ by "More", reads rows as "Usage <name> <count>", taps "Copy usage", and expects
 * the sheet's row count in Copy's log line. A rename here would only fail on the phone, so it's pinned here.
 */
class DriverUsageContractTest {
    private val driver = File("../probes/m4wp3/drive-companion.sh").readText()
    private val parser = File("../probes/m4wp3/usage_counts.py").readText()

    @Test
    fun `the driver opens the sheet and copies by the app's labels`() {
        assertTrue("at \"$MORE_KEY\"" in driver, "drive-companion.sh must find ⋯ by \"$MORE_KEY\"")
        assertTrue("at \"$USAGE_COPY\"" in driver, "drive-companion.sh must find Copy by \"$USAGE_COPY\"")
    }

    @Test
    fun `every sheet row matches the parser's row pattern`() {
        val pattern = Regex("""ROW = re\.compile\(r"(.+)"\)""").find(parser)?.groupValues?.get(1)
        kotlin.test.assertNotNull(pattern, "usage_counts.py's ROW pattern")
        val row = Regex(pattern)
        val counts = UsageCounts(mapOf("agent2" to 3))
        for ((name, n) in counts.rows()) {
            val m = row.matchEntire(usageRow(name, n))
            kotlin.test.assertNotNull(m, usageRow(name, n))
            assertEquals(listOf(name, "$n"), m.groupValues.drop(1))
        }
    }

    @Test
    fun `the driver's expected row count is the sheet's`() {
        assertTrue("-eq ${UsageNames.all().size} ]]" in driver, "drive-companion.sh must expect ${UsageNames.all().size} rows")
    }
}
