package com.claudesk.companion.secrets

import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Stored-password condition 4, "never backed up" (arch → Security model). The manifest and the extraction
 * rules were written in M2 WP1; this pins them so a later edit can't loosen either one (M3 WBS 2.5).
 * Unit tests run with the module directory as the working directory.
 */
class BackupRulesTest {
    private val androidNs = "http://schemas.android.com/apk/res/android"
    private val domains = setOf("root", "file", "database", "sharedpref", "external")

    private fun parse(path: String): Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(File(path)).documentElement
    }

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    @Test
    fun `both cloud backup and device transfer exclude every domain`() {
        val rules = parse("src/main/res/xml/data_extraction_rules.xml")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val blocks = rules.children(section)
            assertEquals(1, blocks.size, "one <$section>")
            val block = blocks.single()
            assertTrue(block.children("include").isEmpty(), "<$section> includes nothing")
            val excluded =
                block
                    .children("exclude")
                    .filter { it.getAttribute("path") == "." }
                    .map { it.getAttribute("domain") }
                    .toSet()
            assertEquals(domains, excluded, "<$section> excludes every domain at path \".\"")
        }
    }

    @Test
    fun `the manifest turns backup off and points at those rules`() {
        val app = parse("src/main/AndroidManifest.xml").children("application").single()
        assertEquals("false", app.getAttributeNS(androidNs, "allowBackup"))
        assertEquals("false", app.getAttributeNS(androidNs, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(androidNs, "dataExtractionRules"))
    }
}
