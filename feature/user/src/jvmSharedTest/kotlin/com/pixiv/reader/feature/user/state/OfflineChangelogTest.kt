package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.network.update.ReleaseHistory
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineChangelogTest {
    @Test
    fun historyKeepsAllVersionsAndCanCompareTwoOlderReleases() {
        val archive = OfflineChangelog { name ->
            assertEquals("history.json", name)
            """{"schemaVersion":1,"entries":[
                {"tag":"v0.7.1","notes":"old"},
                {"tag":"v0.8.4","notes":"current"},
                {"tag":"v0.7.2","notes":"first"},
                {"tag":"v0.7.3-beta.1","notes":"preview"},
                {"tag":"v0.8.0","notes":"second"},
                {"tag":"v0.8.1","notes":"third"},
                {"tag":"v0.8.2","notes":"fourth"},
                {"tag":"v0.8.3","notes":"fifth"},
                {"tag":"v0.1.1","notes":null}
            ]}""".byteInputStream()
        }
        assertEquals(9, archive.entries.size)
        assertEquals("v0.8.4", archive.entries.first().tag)
        assertNull(archive.entries.last().notes)
        assertTrue(archive.fallback.isEmpty())
        assertEquals(
            listOf("v0.8.3", "v0.8.2", "v0.8.1", "v0.8.0", "v0.7.2"),
            ReleaseHistory.between(archive.entries, "v0.7.1", "v0.8.3").map { it.tag },
        )
    }

    @Test
    fun missingOrIncompatibleHistoryFallsBackToCurrentNotes() {
        for (history in listOf(null, "invalid", """{"schemaVersion":2,"entries":[]}""")) {
            val archive = OfflineChangelog { name ->
                when (name) {
                    "history.json" -> history?.byteInputStream() ?: throw IOException()
                    "CHANGELOG.md" -> "  ### 当前版本\n".byteInputStream()
                    else -> error(name)
                }
            }
            assertTrue(archive.entries.isEmpty())
            assertEquals("### 当前版本", archive.fallback)
        }
    }

    @Test fun malformedBytesAndOversizedArchivesCloseStreamsAndReadOnlyOneFallback() {
        val prefix = """{"schemaVersion":1,"entries":[{"tag":"v1.0.0","notes":"""".encodeToByteArray()
        val damaged = prefix + byteArrayOf(-1) + """"}]}""".encodeToByteArray()
        for (data in listOf(damaged, ByteArray(ReleaseHistory.MAX_BYTES + 1))) {
            val opened = mutableListOf<String>()
            val closed = mutableListOf<String>()
            val archive = OfflineChangelog { name ->
                opened.add(name)
                val bytes = if (name == "history.json") data else "### 内置版本".encodeToByteArray()
                object : java.io.ByteArrayInputStream(bytes) {
                    override fun close() {
                        closed.add(name)
                        super.close()
                    }
                }
            }
            assertTrue(archive.entries.isEmpty())
            assertEquals("### 内置版本", archive.fallback)
            assertEquals(listOf("history.json", "CHANGELOG.md"), opened)
            assertEquals(opened, closed)
        }
    }

    @Test fun absentClasspathHistoryStillShowsThePackagedMarkdown() {
        val archive = OfflineChangelog { name ->
            if (name == "CHANGELOG.md") "  内置说明  ".byteInputStream() else null
        }
        assertTrue(archive.entries.isEmpty())
        assertEquals("内置说明", archive.fallback)
    }

    @Test
    fun bothFilesMissingLeavesAnEmptyState() {
        val archive = OfflineChangelog { throw IOException() }
        assertTrue(archive.entries.isEmpty())
        assertTrue(archive.fallback.isEmpty())
    }
}
