package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.data.DesktopLibrary
import androidx.compose.ui.text.font.FontWeight
import org.tukaani.xz.SingleXZInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TabletFontTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun offlineCollectionPreservesOriginalAndRegionalWeights() {
        val path = "fonts/NotoSansCJK-wght-400-900.otf.ttc"
        assertNull(javaClass.getResource("/$path"))
        val compressed = checkNotNull(javaClass.getResourceAsStream("/$path.xz"))
        SingleXZInputStream(compressed.buffered()).use {
            assertArrayEquals(Files.readAllBytes(Path.of("src/main/resources/$path")), it.readBytes())
        }
        val families = listOf("zh-CN", "zh-TW", "ja").flatMap { language ->
            (400..900 step 100).map { TabletTypefaces.cjk(language, FontWeight(it)) }
        }
        assertEquals(18, families.distinct().size)
        assertSame(families.first(), TabletTypefaces.cjk("en-US", FontWeight.Normal))
        assertSame(families[6], TabletTypefaces.cjk("zh-Hant", FontWeight.Normal))
        assertTrue(TabletTypefaces.cjk("ko", FontWeight.Normal) !in families)
    }

    @Test fun cachedCollectionRecoversFromTruncationStaleBytesAndUnwritableTarget() {
        val cache = folder.root.toPath().resolve("cjk.ttc")
        val original = Files.readAllBytes(Path.of("src/main/resources/fonts/NotoSansCJK-wght-400-900.otf.ttc"))
        Files.write(cache, byteArrayOf(1))
        assertArrayEquals(original, TabletTypefaces.fontBytes(cache))
        val stale = Files.readAllBytes(cache)
        assertArrayEquals(original, stale)
        stale[1024] = stale[1024].inc()
        Files.write(cache, stale)
        assertArrayEquals(original, TabletTypefaces.fontBytes(cache))
        assertArrayEquals(original, Files.readAllBytes(cache))
        assertArrayEquals(original, TabletTypefaces.fontBytes(cache))
        assertArrayEquals(original, TabletTypefaces.fontBytes(cache.resolve("blocked")))
    }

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
