package com.pixiv.reader.core.data

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLinksTest {
    private val entry = DownloadEntryEntity(
        targetType = "illust",
        targetId = 42L,
        pageCount = 3,
        coverUrl = "https://img/cover",
    )

    @Test
    fun `单页和整作按下载范围取快照，重复记录只计一次`() = runTest {
        val snapshot = """{"id":42,"originalUrls":["https://img/0","https://img/1","https://img/2"]}"""
        val single = entry.copy(payloadJson = snapshot.dropLast(1) + ""","downloadPageIndex":1}""")
        val one = resolveDownloadLinks(listOf(single, single)) { throw AssertionError("有快照不应发起请求") }
        assertEquals(DownloadLinks(1, listOf("https://img/1")), one)

        val scoped = entry.copy(scopeKey = "page:1", payloadJson = snapshot)
        assertEquals(one, resolveDownloadLinks(listOf(scoped)) { throw AssertionError() })
        val damaged = single.copy(scopeKey = "page:0")
        assertEquals(DownloadLinks(0, emptyList()), resolveDownloadLinks(listOf(damaged)) { throw AssertionError() })

        val whole = entry.copy(payloadJson = snapshot)
        val all = resolveDownloadLinks(listOf(whole, single)) { throw AssertionError("有快照不应发起请求") }
        assertEquals(DownloadLinks(1, listOf("https://img/0", "https://img/1", "https://img/2")), all)
    }

    @Test
    fun `压缩过的旧快照按原始下标回查，缺页不会错取下一张或分享整作`() = runTest {
        val single = entry.copy(
            payloadJson = """{"downloadPageIndex":1,"originalUrls":["https://img/0","https://img/2"]}""",
        )
        val result = resolveDownloadLinks(listOf(single)) { listOf(null, "https://img/1", "https://img/2") }
        assertEquals(DownloadLinks(1, listOf("https://img/1")), result)
        val missing = resolveDownloadLinks(listOf(single)) { listOf("https://img/0", null, "https://img/2") }
        assertEquals(DownloadLinks(0, emptyList()), missing)
        val offline = resolveDownloadLinks(listOf(single)) { throw java.io.IOException() }
        assertEquals(DownloadLinks(0, emptyList()), offline)
    }

    @Test
    fun `受损或越界的单页标记和无关条目不参与请求或导出`() = runTest {
        val skipped = listOf(
            entry.copy(targetType = "novel"),
            entry.copy(targetType = "unknown"),
            entry.copy(targetId = 0L),
            entry.copy(payloadJson = """{"downloadPageIndex":-1}"""),
            entry.copy(payloadJson = """{"downloadPageIndex":3}"""),
            entry.copy(payloadJson = """{"downloadPageIndex":"0"}"""),
            entry.copy(payloadJson = """{"downloadPageIndex":null}"""),
            entry.copy(payloadJson = """{"id":99,"originalUrls":["https://other"]}"""),
            entry.copy(payloadJson = """{"downloadPageIndex":"""),
        )
        assertEquals(DownloadLinks(0, emptyList()), resolveDownloadLinks(skipped) { throw AssertionError() })
    }

    @Test
    fun `同一动图多种格式只请求一次且合并重复链接`() = runTest {
        val gif = entry.copy(targetType = "ugoira", format = "GIF")
        val targets = listOf(gif, gif.copy(format = "MP4"), entry.copy(targetId = 17L))
        val calls = mutableListOf<Long>()
        val result = resolveDownloadLinks(targets) {
            calls += it.targetId
            listOf("https://img/" + it.targetId)
        }
        assertEquals(listOf(42L, 17L), calls)
        assertEquals(DownloadLinks(2, listOf("https://img/42", "https://img/17")), result)
    }

    @Test fun animationUsesTheArchiveEvenWhenTheCardContainsAStillImage() = runTest {
        val gif = entry.copy(targetType = "ugoira", format = "GIF", pageCount = 1,
            payloadJson = """{"id":42,"originalUrls":["https://img/still"]}""")
        var calls = 0
        val result = resolveDownloadLinks(listOf(gif, gif.copy(format = "ZIP"))) {
            calls++
            listOf("https://img/animation.zip")
        }
        assertEquals(DownloadLinks(1, listOf("https://img/animation.zip")), result)
        assertEquals(1, calls)
    }

    @Test fun invalidKeysAndCoverLineBreaksCannotExpandTheExport() = runTest {
        val invalid = listOf(entry.copy(scopeKey = "page:3"), entry.copy(format = "MP4"),
            entry.copy(targetType = "ugoira", scopeKey = "page:1", format = "MP4"))
        assertEquals(DownloadLinks(0, emptyList()), resolveDownloadLinks(invalid) { throw AssertionError("bad key") })
        val unsafe = entry.copy(coverUrl = "https://img/safe\r\nfile:///private")
        val result = resolveDownloadLinks(listOf(unsafe)) { listOf("file:///private", "https://user:pw@img/hidden") }
        assertEquals(DownloadLinks(1, listOf("https://www.pixiv.net/artworks/42")), result)
    }

    @Test fun wholeWorkRecoversHolesWithoutShiftingPublishedPageIndexes() = runTest {
        val item = entry.copy(payloadJson = """{"id":42,"originalUrls":["https://img/0",null,"https://img/2"]}""")
        val calls = mutableListOf<Long>()
        val urls = listOf("https://img/0", "https://img/1", "https://img/2")
        val links = resolveDownloadLinks(listOf(item, item.copy(scopeKey = "page:1"))) {
            calls += it.targetId
            listOf(null, urls[1], null)
        }
        assertEquals(DownloadLinks(1, urls), links)
        assertEquals(listOf(42L), calls)
    }

    @Test
    fun `取消准备时不继续请求也不把取消视作缺图`() = runTest {
        val failure = runCatching {
            resolveDownloadLinks(listOf(entry)) { throw CancellationException() }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
    }
}
