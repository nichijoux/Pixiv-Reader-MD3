package com.pixiv.reader.core.download

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IllustGalleryExporterTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun cancellationDuringPrivateCopyRemovesOnlyTheNewFile() {
        val dir = root.newFolder("copies")
        val old = File(dir, "page.jpg").apply { writeText("old") }
        val source = root.newFile("new").apply { writeBytes(ByteArray(4 * DEFAULT_BUFFER_SIZE) { 1 }) }
        var calls = 0
        val result = runCatching {
            exportPrivateGalleryCopy(source, dir, "page.jpg") {
                if (++calls == 5) throw kotlinx.coroutines.CancellationException()
            }
        }
        assertTrue(result.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertEquals(listOf(old), dir.listFiles()!!.toList())
        assertEquals("old", old.readText())
        assertTrue(runCatching { exportPrivateGalleryCopy(source, dir, "../escape.jpg") }.isFailure)
    }

    @Test fun failedReceiptNeverExposesAPendingEntry() {
        val previous = root.newFile(".p_1.jpg.gallery").apply { writeText("dst\nold") }
        val blocker = root.newFolder(".p_1.jpg.gallery.tmp")
        var removed: String? = null
        val result = runCatching {
            publishGalleryCopy(
                create = { "new" },
                write = { writePublicationReceipt(previous, "dst\n$it") },
                publish = { error("Unrecorded") },
                discard = { removed = it },
            )
        }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("new", removed)
        assertEquals("dst\nold", previous.readText())
        blocker.delete()
        writePublicationReceipt(previous, "dst\nnew")
        assertEquals(listOf("dst", "new"), previous.readLines())
    }

    @Test fun nullInsertFailsBeforeWritingOrDeleting() {
        val calls = mutableListOf<String>()
        val result = runCatching {
            publishGalleryCopy<String>(
                create = { null },
                write = { calls.add("write") },
                publish = { calls.add("publish"); 1 },
                discard = { calls.add("discard") },
            )
        }
        assertTrue(result.isFailure)
        assertTrue(calls.isEmpty())
    }

    @Test fun writeFailureDiscardsOnlyPendingEntryAndPreservesOriginalFailure() {
        val entries = mutableSetOf("old")
        val failure = IOException("no space")
        val result = runCatching {
            publishGalleryCopy(
                create = { "new".also { entries.add(it) } },
                write = { throw failure },
                publish = { error("incomplete") },
                discard = { entries.remove(it); throw IOException("cleanup") },
            )
        }
        assertSame(failure, result.exceptionOrNull())
        assertEquals(setOf("old"), entries)
    }

    @Test fun publishRequiresExactlyOneRowAndKeepsExistingEntries() {
        for (count in listOf(0, 1)) {
            val entries = mutableSetOf("old")
            val result = runCatching {
                publishGalleryCopy(
                    create = { "new".also { entries.add(it) } },
                    write = { assertEquals("new", it) },
                    publish = { count },
                    discard = { entries.remove(it) },
                )
            }
            assertEquals(count == 1, result.isSuccess)
            assertEquals(if (count == 1) setOf("old", "new") else setOf("old"), entries)
        }
    }

    @Test fun privateGalleryPreservesCollisionsAndReusesIdenticalRetry() {
        val dir = root.newFolder("gallery")
        val old = File(dir, "photo.jpg").apply { writeBytes(ByteArray(DEFAULT_BUFFER_SIZE + 1)) }
        val source = root.newFile("source").apply {
            writeBytes(ByteArray(DEFAULT_BUFFER_SIZE + 1).also { it[it.lastIndex] = 1 })
        }
        repeat(2) { exportPrivateGalleryCopy(source, dir, old.name) }
        assertEquals(2, dir.listFiles()!!.size)
        assertEquals(0, old.readBytes().last().toInt())
        assertTrue(source.readBytes().contentEquals(File(dir, "photo (1).jpg").readBytes()))
    }

    @Test fun privateGalleryFailureLeavesNoPartialOrOverwrittenFile() {
        val dir = root.newFolder("gallery")
        val old = File(dir, "photo.jpg").apply { writeText("original") }
        val result = runCatching { exportPrivateGalleryCopy(File(root.root, "missing"), dir, old.name) }
        assertTrue(result.isFailure)
        assertEquals(listOf(old), dir.listFiles()!!.toList())
        assertEquals("original", old.readText())
    }
}
