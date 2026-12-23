package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TabletFontTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun invalidFontDoesNotReplaceImportAndFontRemainsLocal() = runBlocking {
        val root = folder.root.toPath()
        DesktopLibrary(root, 7).use { library ->
            val actions = HostActions(library, null, root)
            assertNull(actions.currentFont())
            actions.importFontFrom(Path.of("src/main/resources/fonts/Roboto-Regular.ttf"))
            assertNotNull(actions.currentFont())
            val invalid = Files.createFile(root.resolve("invalid.ttf"))
            assertTrue(runCatching { actions.importFontFrom(invalid) }.isFailure)
            assertNotNull(actions.currentFont())
            assertFalse(library.exportJson().contains("reader-font.bin"))
            DesktopLibrary(root, 8).use { other ->
                assertNull(HostActions(other, null, root).currentFont())
            }
        }
        DesktopLibrary(root, 7).use { reopened ->
            val actions = HostActions(reopened, null, root)
            assertNotNull(actions.currentFont())
            actions.clearFont()
            assertNull(actions.currentFont())
        }
    }
}
