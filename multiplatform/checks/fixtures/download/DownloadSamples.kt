package com.pixiv.reader.testing

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 各宿主只注入本地响应。帧按元数据排序，ZIP 有意反序。 */
object DownloadSamples {
    const val url = "https://i.pximg.net/img-original/sample.jpg"
    val interrupted = ByteArray(128 * 1024) { it.toByte() }
    const val preview = "https://i.pximg.net/img-master/sample.jpg"
    val mixedPages = listOf(
        Triple("  ", preview, url),
        Triple(null, null, null),
        Triple("https://i.pximg.net/img-master/final.png", "", " "),
    )
    val expectedDisplay = listOf(preview, "", "https://i.pximg.net/img-master/final.png")
    val expectedOriginal = listOf(url, "", "")
    val frameTimes = listOf("second.jpg" to 70, "first.jpg" to 120, "second.jpg" to 30)
    val frameBytes = listOf(2, 1, 2)
    val invalidFrames = listOf(
        listOf("one/a.jpg", "two/a.jpg"),
        listOf("../frame.jpg"),
        listOf("a.JPG", "a.jpg"),
        listOf("data.zip"),
        emptyList(),
    )
    fun archive(names: List<String> = listOf("first.jpg", "second.jpg")) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            names.forEachIndexed { index, name ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(index + 1)
                zip.closeEntry()
            }
        }
    }.toByteArray()

    data class Response(val code: Int, val range: String?, val body: String, val expected: String)
    val transfers = listOf(
        Response(200, null, "new", "new"),
        Response(206, "bytes 3-5/6", "def", "abcdef"),
        Response(206, "bytes 2-5/6", "cdef", "fresh"),
        Response(416, "bytes */7", "", "fresh"),
        Response(416, "bytes */3", "", "abc"),
        Response(416, "bytes 0-2/3", "", "fresh"),
    )

    val authorWorks = listOf(0L, 11L, 12L, 13L, 13L, 14L, 15L)
    const val adult = 11L
    const val animation = 12L
    const val quota = 2
    val accepted = listOf(13L, 14L)
}
