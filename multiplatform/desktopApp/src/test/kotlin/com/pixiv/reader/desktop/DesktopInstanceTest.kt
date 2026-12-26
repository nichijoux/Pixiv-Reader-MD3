package com.pixiv.reader.desktop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class DesktopInstanceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun coldStartWarmReturnAndSecondLaunch() {
        val directory = folder.root.toPath()
        val queue = LinkedBlockingQueue<String>()
        val cold = "pixiv://account/login?code=cold"
        val warm = "pixiv://account/login?code=warm"
        val first = requireNotNull(DesktopInstance.open(directory, cold) { queue.add(it) })
        first.use {
            assertEquals(cold, queue.poll(2, TimeUnit.SECONDS))
            assertNull(DesktopInstance.open(directory, warm) { error("second owner") })
            assertEquals(warm, queue.poll(2, TimeUnit.SECONDS))
            assertFalse(Files.readString(directory.resolve("instance")).contains("code="))
            assertNull(DesktopInstance.open(directory, "https://example.org") { error("second owner") })
            assertEquals("", queue.poll(2, TimeUnit.SECONDS))
        }
        assertFalse(Files.exists(directory.resolve("instance")))
        requireNotNull(DesktopInstance.open(directory, "") { error("unexpected callback") }).close()
    }

    @Test fun windowsHandlerQuotesOneUriAndTheFullUnicodePath() {
        val path = Path.of("C:/本地程序/Pixiv Reader/PixivReader.exe")
        assertEquals("\"$path\" \"%1\"", ProtocolRegistration.windowsCommand(path))
        assertThrows(IllegalArgumentException::class.java) {
            ProtocolRegistration.windowsCommand(Path.of("C:/%1/PixivReader.exe"))
        }
    }

    @Test fun onlyMissingPixivReaderLaunchersWithTheOriginalCommandCanBeRepaired() {
        val launcher = folder.newFolder("旧版本 Pixiv Reader").toPath().resolve("PixivReader.exe")
        val label = "URL:Pixiv Reader"
        val command = ProtocolRegistration.windowsCommand(launcher)
        Files.createFile(launcher)
        assertFalse(ProtocolRegistration.staleWindowsHandler(label, command))
        Files.delete(launcher)
        assertTrue(ProtocolRegistration.staleWindowsHandler(label, command))
        assertFalse(ProtocolRegistration.staleWindowsHandler("URL:Other", command))
        assertFalse(ProtocolRegistration.staleWindowsHandler(label, command.replace("PixivReader.exe", "Other.exe")))
        assertFalse(ProtocolRegistration.staleWindowsHandler(label, "$command --extra"))
        assertFalse(ProtocolRegistration.staleWindowsHandler(label, "\"PixivReader.exe\" \"%1\""))
        assertFalse(ProtocolRegistration.staleWindowsHandler(label, "\"\\\\server\\share\\PixivReader.exe\" \"%1\""))
    }

    @Test fun sameNamedHandlerFromAnotherInstallIsNeverOverwritten() {
        val handler = folder.root.toPath().resolve("test.desktop")
        val old = "[Desktop Entry]\nName=Pixiv Reader\nExec=old %u\n"
        val next = old.replace("old", "new")
        assertTrue(ProtocolRegistration.prepareHandler(handler, old))
        assertTrue(ProtocolRegistration.prepareHandler(handler, old))
        assertFalse(ProtocolRegistration.prepareHandler(handler, next))
        assertEquals(old, Files.readString(handler))
    }

    @Test fun linuxHandlerQuotesPathsAndTakesOneUri() {
        if (System.getProperty("os.name").startsWith("Windows")) return
        val entry = ProtocolRegistration.desktopEntry(Path.of("/opt/Pixiv Reader/bin/PixivReader"))
        assertTrue(entry.contains("Exec=\"/opt/Pixiv Reader/bin/PixivReader\" %u"))
        assertTrue(entry.contains("MimeType=x-scheme-handler/pixiv;"))
        assertThrows(IllegalArgumentException::class.java) {
            ProtocolRegistration.desktopEntry(Path.of("/tmp/a\nHidden=true"))
        }
    }
}
