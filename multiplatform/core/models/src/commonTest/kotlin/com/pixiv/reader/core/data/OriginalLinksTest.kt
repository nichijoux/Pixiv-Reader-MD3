package com.pixiv.reader.core.data

import com.pixiv.reader.core.common.download.DownloadTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OriginalLinksTest {
    private val image = DownloadTarget("illust", 41, "", "")
    private val animation = DownloadTarget("ugoira", 41, "MP4", "")

    @Test fun missingPagesAndRepeatedFormatsResolveOnceInSnapshotOrder() = runTest {
        val rows = listOf(image, image.copy(scope = "page:1"), animation, animation.copy(format = "GIF"), image)
        val calls = mutableListOf<DownloadTarget>()
        val result = resolveOriginalLinks(rows, extract = {
            ExportSnapshot(it, 3, listOf("https://img/a", null, "https://img/c"), "https://img/cover")
        }) {
            calls += it
            if (it.type == "ugoira") listOf("https://zip/41") else listOf(null, "https://img/b", null)
        }
        assertEquals(listOf(image, animation), calls)
        assertEquals(DownloadLinks(1, listOf("https://img/a", "https://img/b", "https://img/c", "https://zip/41")), result)
    }

    @Test fun staleConnectionDropsEvenTheLastResponseAndStopsTheNextLookup() = runTest {
        for (rows in listOf(listOf(image), listOf(image, animation))) {
            var calls = 0
            var current = true
            assertFailsWith<CancellationException> {
                resolveOriginalLinks(rows, { current }, { ExportSnapshot(it, 1, emptyList(), null) }) {
                    current = false
                    calls++
                    listOf("https://img/late")
                }
            }
            assertEquals(1, calls)
        }
    }

    @Test fun invalidTargetsCannotWidenAndInvalidLinesCannotEscape() = runTest {
        val rows = listOf(image.copy(id = 0), image.copy(scope = "page:2"), image.copy(scope = "page:00"),
            image.copy(scope = "page:1"), animation.copy(scope = "page:0"), animation.copy(id = 77))
        val result = resolveOriginalLinks(rows, extract = {
            ExportSnapshot(it, 2, listOf(null, "https://img/name\nextra"), "file:///private")
        }) { listOf("https://user@img/hidden", "invalid") }
        assertEquals(DownloadLinks(1, listOf("https://www.pixiv.net/artworks/77")), result)
    }
}
