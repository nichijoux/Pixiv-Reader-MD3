package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class DesktopConsentTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun missingCorruptOrUnrecognizedVersionRequiresConfirmation() = runBlocking {
        val root = folder.root.toPath()
        assertFalse(DesktopConsent(root).accepted.value)
        val marker = root.resolve("disclaimer-version")
        for (value in listOf(byteArrayOf(), byteArrayOf(0), byteArrayOf(1, 2), byteArrayOf(2))) {
            Files.write(marker, value)
            assertFalse(DesktopConsent(root).accepted.value)
        }
        DesktopConsent(root).accept()
        assertTrue(DesktopConsent(root).accepted.value)
        assertFalse(DesktopConsent(folder.newFolder("separate").toPath()).accepted.value)
    }

    @Test fun queueWaitsForLocalConsentAndBackupCannotGrantIt() = runBlocking {
        val root = folder.root.toPath()
        val book = Work(12, Kind.NOVEL, "fixture", Creator(2, "fixture"))
        val task = Download(DownloadKey("novel", 12, "txt"), book, 0, "cancelled", .5f)
        DesktopLibrary(root, 0).use { db ->
            db.put(task)
            db.importJson("""{"schemaVersion":1,"preferences":{"disclaimerAcceptedVersion":1}}""")
        }
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        try {
            withTimeout(8_000) {
                val ready = session.status.filterIsInstance<DesktopSession.Status.Ready>().first()
                with(ready.services) {
                    assertFalse(consent.accepted.value)
                    assertTrue(downloads.entries.value.isEmpty())
                    consent.accept()
                    assertEquals(task, downloads.entries.first { it.isNotEmpty() }.single())
                }
            }
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
        }
    }
}
