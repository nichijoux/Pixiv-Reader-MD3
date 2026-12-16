package com.pixiv.reader.core.network.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseHistoryTest {

    private fun history(vararg tags: String) = ReleaseHistory.parse(
        tags.joinToString(prefix = """{"schemaVersion":1,"entries":[""", postfix = "]}") {
            """{"tag":"$it","notes":"$it"}"""
        },
    )

    @Test
    fun `skipping patches returns five official releases and not their beta increments`() {
        val entries = history(
            "v0.8.3", "v0.8.4", "v0.7.1", "v0.7.2-beta.1", "v0.7.2", "v0.7.3-beta.5",
            "v0.8.0", "v0.8.1-beta.2", "v0.8.1", "v0.8.2",
        )
        assertEquals(
            listOf("v0.8.3", "v0.8.2", "v0.8.1", "v0.8.0", "v0.7.2"),
            ReleaseHistory.between(entries, "0.7.1", "v0.8.3").map { it.tag },
        )
        assertEquals(listOf("v0.8.3"), ReleaseHistory.between(entries, "v0.8.2", "0.8.3").map { it.tag })
        assertTrue(entries.any { it.tag == "v0.7.3-beta.5" })
    }

    @Test
    fun `preview target includes only open cycle increments and newer official summaries`() {
        val entries = history("v0.7.2-beta.2", "v0.7.2", "v0.7.3-beta.1", "v0.7.3-beta.2", "v0.8.0", "v0.8.1-beta.1")
        assertEquals(
            listOf("v0.7.3-beta.2", "v0.7.3-beta.1", "v0.7.2"),
            ReleaseHistory.between(entries, "0.7.1", "0.7.3-beta.2").map { it.tag },
        )
        assertEquals(
            listOf("v0.7.3-beta.2"),
            ReleaseHistory.between(entries, "0.7.3-beta.1", "0.7.3-beta.2").map { it.tag },
        )
        assertEquals(
            listOf("v0.8.1-beta.1", "v0.8.0"),
            ReleaseHistory.between(entries, "0.7.3-beta.1", "0.8.1-beta.1").map { it.tag },
        )
        assertFalse(ReleaseHistory.between(entries, "0.7.2-beta.2", "0.7.2").single().isPrerelease)
    }

    @Test
    fun `numeric order accepts missing start but not missing target downgrade or invalid endpoints`() {
        val tags = listOf("v0.10.0", "v0.10.0-rc.1", "v0.10.0-beta.10", "v0.10.0-beta.2", "v0.10.0-alpha.99", "v0.9.9")
        val entries = history(*tags.reversed().toTypedArray())
        assertEquals(tags, entries.map { it.tag })
        assertEquals(
            tags.subList(2, 6),
            ReleaseHistory.between(entries, "0.9.1", "0.10.0-beta.10").map { it.tag },
        )
        assertTrue(ReleaseHistory.between(entries, "0.9.1", "0.10.1").isEmpty())
        assertTrue(ReleaseHistory.between(entries, "0.10.0", "0.10.0").isEmpty())
        assertTrue(ReleaseHistory.between(entries, "v0.10.0", "0.9.9").isEmpty())
        assertTrue(ReleaseHistory.between(entries, "0.9.1-dev", "0.10.0").isEmpty())
        assertTrue(ReleaseHistory.between(entries, "0.9.1", "0.10.0-debug").isEmpty())
    }

    @Test
    fun `null is an explicit unavailable note and markdown is preserved`() {
        val json = """{"schemaVersion":1,"entries":[{"tag":"v0.1.1","notes":null},{"tag":"v0.1.2","notes":"### 新增\n- **新增**"}]}"""
        val entries = ReleaseHistory.parse(json)
        assertEquals("### 新增\n- **新增**", entries.first().notes)
        assertNull(entries.last().notes)
    }

    @Test
    fun `archive tags must satisfy CI and be unique`() {
        for (tag in listOf(
            "0.1.2", "v0.1", "v0.1.2-rc", "v0.1.2-beta.0", "v0.1.2-ALPHA.1", "v0.1.2-dev.1",
            "v0.01.2", "v0.100.0", "v0.1.100", "v0.1.2-beta.100", "v210.0.0-alpha.1",
        )) {
            assertTrue(tag, history("v0.1.1", tag).isEmpty())
        }
        assertEquals(1, history("v209.99.99").size)
        assertTrue(history("v1.0.0", "v1.0.0").isEmpty())
    }

    @Test
    fun `invalid fields unknown schemas or oversized notes reject the entire archive`() {
        val valid = """{"schemaVersion":1,"entries":[{"tag":"v0.1.1","notes":"test"}]}"""
        listOf(
            valid.replace(":1,", ":2,"),
            valid.replace(":1,", ":\"1\","),
            valid.replace("\"test\"", "[]"),
            valid.replace(",\"notes\":\"test\"", ""),
            valid.replace("test", " "),
            valid.replace("test", "新".repeat(35_000)),
            valid.replace("\"entries\"", "entries"),
            valid + "{}",
            valid.dropLast(2),
            " ".repeat(ReleaseHistory.MAX_BYTES) + valid,
        ).forEach { assertTrue(ReleaseHistory.parse(it).isEmpty()) }
    }
}
