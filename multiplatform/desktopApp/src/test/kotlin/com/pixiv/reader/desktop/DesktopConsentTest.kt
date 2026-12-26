package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class DesktopConsentTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun oldAccountSkipsAppearanceWhilePreservingItsThemeAcrossRestart() = runBlocking {
        val root = folder.root.toPath()
        val theme = Preferences(theme = "dark", language = "ja")
        DesktopLibrary(root, 41).use { it.save(theme) }
        DesktopLibrary(root, 41).use { db ->
            assertFalse(db.appearanceReady.value)
            val ready = com.pixiv.reader.core.common.config.resolveInitialAppearanceSetupComplete(
                stored = null, onboardingComplete = false, activeUid = db.owner)
            assertTrue(ready)
            db.finishAppearance(null, null)
            assertEquals("dark", db.preferences.value.theme)
        }
        DesktopLibrary(root, 0).use { db ->
            assertTrue(db.appearanceReady.value)
            assertEquals("system", db.preferences.value.theme)
        }
        DesktopLibrary(root, 41).use { db ->
            assertTrue(db.appearanceReady.value)
            assertEquals("dark", db.preferences.value.theme)
            assertEquals("ja", db.preferences.value.language)
        }
    }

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

    @Test fun switchingAndLoggingOutDetachOldServicesAndReopenOnlyTheSelectedOwner() = runBlocking {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val root = folder.root.toPath()
        val users = listOf(11, 22).joinToString(",") {
            """{"user":{"id":$it,"name":"actor-$it"},"access_token":"example","refresh_token":"fixture"}"""
        }
        val fixture = """{"active":11,"saved":[$users]}"""
        Files.write(root.resolve("auth-profile"), Crypt32Util.cryptProtectData(fixture.toByteArray()))
        val work = Work(8, Kind.NOVEL, "fixture", Creator(7, "author"))
        val key = DownloadKey("novel", 8, "txt")
        val path = Files.writeString(root.resolve("book.txt"), "saved")
        val saved = Download(key, work, 11, "done", 1f, listOf(path.toString()))
        DesktopLibrary(root, 11).use { db ->
            db.save(Preferences(mirror = "first.example.org", outputFolder = root.toString()))
            db.put(saved)
        }
        DesktopConsent(root).accept()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        suspend fun ready(owner: Long) = withTimeout(8_000) {
            val active = network.state.value
            assertEquals(owner, active.active?.uid ?: 0L)
            session.status.filterIsInstance<DesktopSession.Status.Ready>()
                .first { it.generation == active.generation }.services.also {
                    assertEquals(owner, (it.library as DesktopLibrary).owner)
                }
        }
        try {
            val a = ready(11)
            val previous = AppUi(network, a.library, a.catalog, a.downloads, a.actions, {}, {}, {}, this)
            val sources = network.sources
            assertEquals(saved, a.downloads.entries.value.single())
            a.library.savePosition(8, "", 333, "account A")
            network.setWebCookie("web-a", false)
            network.setWebCookie("site-a", true)
            assertSame(a, ready(11))
            val initial = network.connection.value
            a.library.save(a.library.preferences.value.copy(mirror = "second.example.org"))
            withTimeout(5_000) { network.connection.first { it !== initial } }
            assertSame(a, ready(11))
            assertSame(sources, network.sources)
            network.activate(22)
            val b = ready(22)
            var executed = false
            previous.runTask { executed = true }.join()
            previous.signIn { executed = true }
            assertFalse(executed)
            assertNotSame(a.library, b.library)
            assertNotSame(a.downloads, b.downloads)
            assertFalse(sources.isCurrent())
            assertTrue(runCatching { a.library.position(8, "") }.isFailure)
            assertTrue(runCatching { a.downloads.forget(key) }.isFailure)
            assertEquals(0, b.library.position(8, ""))
            assertTrue(b.downloads.entries.value.isEmpty())
            assertEquals("second.example.org", b.library.preferences.value.mirror)
            network.logout()
            val guest = ready(0)
            assertNotSame(b.library, guest.library)
            assertTrue(guest.downloads.entries.value.isEmpty())
            assertEquals(0, guest.library.position(8, ""))
            network.activate(11)
            val reopened = ready(11)
            assertNotSame(a.library, reopened.library)
            assertFalse(sources.isCurrent())
            assertEquals(saved, reopened.downloads.entries.value.single())
            assertEquals(333, reopened.library.position(8, ""))
            assertEquals("saved", Files.readString(path))
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
        }
        val restarted = DesktopNetwork(root) { error("Unexpected browser") }
        restarted.connection.value.use {
            assertEquals(11L, restarted.state.value.active?.uid)
            assertEquals(11L, restarted.state.value.accounts.single().uid)
        }
    }

    @Test fun networkSaveAppliesBeforeReturningAndFailureKeepsTheDraft() = runBlocking {
        val root = folder.root.toPath()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        try {
            val services = withTimeout(10_000) {
                session.status.filterIsInstance<DesktopSession.Status.Ready>().first().services
            }
            val app = AppUi(network, services.library, services.catalog, services.downloads, services.actions,
                {}, {}, {}, this)
            app.comments.drafts.edit("test", "unsent")
            val original = network.connection.value
            app.changePreferences { it.copy(mirror = " One.EXAMPLE ") }
            assertNotSame(original, network.connection.value)
            assertEquals("one.example", services.library.preferences.value.mirror)
            val active = network.connection.value
            val saved = services.library.preferences.value
            assertTrue(runCatching { app.changePreferences { it.copy(mirror = "http://bad.invalid") } }.isFailure)
            assertSame(active, network.connection.value)
            assertEquals(saved, services.library.preferences.value)
            assertEquals("unsent", app.comments.drafts.read("test"))
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
        }
    }

    @Test fun proxyAndMirrorChangesKeepLibraryQueueAndPendingPosition() = runBlocking {
        val root = folder.root.toPath()
        DesktopConsent(root).accept()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        try {
            withTimeout(10_000) {
                val ready = session.status.filterIsInstance<DesktopSession.Status.Ready>().first()
                val db = ready.services.library
                db.savePosition(12, "", 700, "fixture")
                val proxy = Preferences(proxyHost = "proxy.example.org", proxyPort = 8888)
                for (prefs in listOf(proxy, proxy.copy(socks = true), proxy.copy(mirror = "mirror.example.org"), Preferences())) {
                    val old = network.connection.value
                    db.save(prefs)
                    val next = network.connection.first { it !== old }
                    assertEquals(ready.generation, next.generation)
                    val current = session.status.filterIsInstance<DesktopSession.Status.Ready>().first().services
                    assertSame(db, current.library)
                    assertSame(ready.services.downloads, current.downloads)
                    assertEquals(700, db.position(12, ""))
                }
            }
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
        }
        DesktopLibrary(root, 0).use { assertEquals(700, it.position(12, "")) }
    }
}
