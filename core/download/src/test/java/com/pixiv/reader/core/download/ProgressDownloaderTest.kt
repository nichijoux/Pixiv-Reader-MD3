package com.pixiv.reader.core.download

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples
import org.junit.rules.TemporaryFolder

class ProgressDownloaderTest {
    @Test fun newConnectionKeepsThePrefixAndRejectsBytesFromTheOldRead() = runBlocking {
        var connection = Any()
        val calls = mutableListOf<String?>()
        val oldBody = object : Source {
            var first = true
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (first) {
                    first = false
                    sink.writeUtf8("abc")
                } else {
                    connection = Any()
                    sink.writeUtf8("old")
                }
                return 3L
            }
            override fun timeout() = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        val downloads = ProgressDownloader(temporary.root, Call.Factory { request ->
            calls += request.header("Range")
            TestCall(request) {
                if (calls.size == 1) {
                    Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(body(oldBody, 6)).build()
                } else response(request, 206, "def".toByteArray(), "bytes 3-5/6")
            }
        }, { connection })
        val file = downloads.download(DownloadSamples.url, NAME).getOrThrow()
        assertEquals("abcdef", file.readText())
        assertEquals(listOf(null, "bytes=3-"), calls)
    }

    @Test fun excessByteAfterTheLastChunkDoesNotLeaveACompleteLookingCheckpoint() = runBlocking {
        val file = partial(3)
        val downloads = downloader({ request ->
            response(request, 206, ByteArray(8193), "bytes 3-8194/8195", contentLength = -1L)
        })
        assertTrue(downloads.download(URL, NAME).exceptionOrNull() is EOFException)
        assertArrayEquals(byteArrayOf(1, 1, 1), file.readBytes())
    }

    @Test fun otherAccountStartsCleanAndTheFirstOwnerKeepsItsPrefix() = runBlocking {
        val requests = mutableListOf<String?>()
        val downloads = downloader(
            { request -> requests += request.header("Range"); response(request, 200, "abc".toByteArray(), contentLength = 6) },
            { request -> requests += request.header("Range"); response(request, 200, "xyz".toByteArray(), contentLength = 6) },
            { request -> requests += request.header("Range"); response(request, 206, "def".toByteArray(), "bytes 3-5/6") },
        )
        val account = kotlinx.coroutines.flow.MutableStateFlow(19L)
        for (uid in listOf(19L, 20L, 19L)) {
            account.value = uid
            val result = whileAccountActive(account, uid) {
                downloads.download(URL, NAME)
            }!!
            if (requests.size < 3) assertTrue(result.isFailure)
            else assertEquals("abcdef", result.getOrThrow().readText())
        }
        assertEquals(listOf(null, null, "bytes=3-"), requests)
    }

    @Test fun archiveLimitAppliesToKnownAndStreamingBodiesBeforeAnExcessChunkIsWritten() = runBlocking {
        for (length in listOf(6L, -1L)) {
            val downloads = downloader({ request -> response(request, 200, "abcdef".toByteArray(), contentLength = length) })
            assertTrue(downloads.download(URL, NAME, maxBytes = 4).isFailure)
            assertEquals(0L, File(temporary.root, NAME).length())
        }
        val file = partial(3)
        val downloads = downloader({ request -> response(request, 206, "xyz".toByteArray(), "bytes 3-5/6") })
        assertTrue(downloads.download(URL, NAME, maxBytes = 5).isFailure)
        assertEquals(3L, file.length())
    }

    @Test fun rejectedFallbackDoesNotDestroyTheLastValidPrefix() = runBlocking {
        val file = partial(3)
        val downloads = downloader(
            { request -> response(request, 416, byteArrayOf(), "bytes */8") },
            { request -> response(request, 503, byteArrayOf()) },
        )
        val result = downloads.download(URL, NAME)
        assertEquals(503, (result.exceptionOrNull() as HttpDownloadException).code)
        assertArrayEquals(byteArrayOf(1, 1, 1), file.readBytes())
    }

    @Test fun sharedInterruptedWriteNeverReturnsSuccess() = runBlocking {
        val data = DownloadSamples.interrupted
        val downloads = downloader({ request -> response(request, 200, data) })
        val failure = runCatching {
            downloads.download(DownloadSamples.url, NAME) { _, _ -> throw kotlinx.coroutines.CancellationException() }
        }
        assertTrue(failure.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        val bytes = File(temporary.root, NAME).readBytes()
        assertTrue(bytes.size in 1 until data.size)
        assertArrayEquals(data.copyOf(bytes.size), bytes)
    }

    @Test fun sharedOfflineTransfersUseTheRequestedOffsetOrReplaceIt() = runBlocking {
        for (sample in DownloadSamples.transfers) {
            val file = File(temporary.root, NAME).apply { writeText("abc") }
            var requests = 0
            val downloads = downloader(
                { req ->
                    requests++
                    assertEquals("bytes=3-", req.header("Range"))
                    response(req, sample.code, sample.body.toByteArray(), sample.range)
                },
                { req ->
                    requests++
                    assertEquals(null, req.header("Range"))
                    response(req, 200, "fresh".toByteArray())
                },
            )
            assertEquals(sample.expected, downloads.download(DownloadSamples.url, NAME).getOrThrow().readText())
            assertEquals(sample.expected, file.readText())
            assertEquals(if (sample.expected == "fresh") 2 else 1, requests)
        }
    }

    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `206 只收到一个完整分段仍不得把部分文件标为成功`() = runBlocking {
        val file = partial(100)
        val downloader = downloader({ request -> response(request, 206, ByteArray(100), "bytes 100-199/500") })

        val result = downloader.download(URL, NAME)

        assertTrue(result.exceptionOrNull() is EOFException)
        assertEquals(200L, file.length())
    }

    @Test
    fun `206 未知正文长度时也必须收到范围内全部字节`() = runBlocking {
        val file = partial(100)
        val downloader = downloader({ request ->
            response(request, 206, ByteArray(100), "bytes 100-499/500", contentLength = -1L)
        })

        assertTrue(downloader.download(URL, NAME).exceptionOrNull() is EOFException)
        assertEquals(200L, file.length())
    }

    @Test
    fun `206 正文超过声明范围也不得成功`() = runBlocking {
        partial(100)
        val downloader = downloader({ request -> response(request, 206, ByteArray(150), "bytes 100-199/200") })

        assertTrue(downloader.download(URL, NAME).exceptionOrNull() is EOFException)
    }

    @Test
    fun `206 完整续传保留前缀并追加余下全部内容`() = runBlocking {
        val file = partial(100)
        val requests = mutableListOf<Request>()
        val downloader = downloader({ request ->
            requests += request
            response(request, 206, ByteArray(400) { 2 }, "bytes 100-499/500")
        })

        assertTrue(downloader.download(URL, NAME).isSuccess)
        assertEquals("bytes=100-", requests.single().header("Range"))
        assertArrayEquals(ByteArray(100) { 1 } + ByteArray(400) { 2 }, file.readBytes())
    }

    @Test
    fun `206 未提供文件总长时回退不带 Range 的全量请求`() = runBlocking {
        val file = partial(100)
        val requests = mutableListOf<Request>()
        val downloader = downloader(
            { request ->
                requests += request
                response(request, 206, ByteArray(100), "bytes 100-199/*")
            },
            { request ->
                requests += request
                response(request, 200, ByteArray(500) { 3 })
            },
        )

        assertTrue(downloader.download(URL, NAME).isSuccess)
        assertEquals(listOf("bytes=100-", null), requests.map { it.header("Range") })
        assertArrayEquals(ByteArray(500) { 3 }, file.readBytes())
    }

    @Test
    fun `200 已知长度正文截断时失败并保留临时文件`() = runBlocking {
        val downloader = downloader({ request -> response(request, 200, ByteArray(100), contentLength = 500L) })

        assertTrue(downloader.download(URL, NAME).exceptionOrNull() is EOFException)
        assertEquals(100L, File(temporary.root, NAME).length())
    }

    @Test
    fun `416 仅在已有文件长度恰好匹配时复用`() = runBlocking {
        val file = partial(100)
        val downloader = downloader({ request -> response(request, 416, byteArrayOf(), "bytes */100") })

        assertTrue(downloader.download(URL, NAME).isSuccess)
        assertArrayEquals(ByteArray(100) { 1 }, file.readBytes())
    }

    @Test
    fun `等待 execute 响应头时取消会立即取消 Call`() = assertCancellation(blockInBody = false)

    @Test
    fun `流式读取正文时取消会立即取消 Call 并保留已写入部分`() = assertCancellation(blockInBody = true)

    private fun assertCancellation(blockInBody: Boolean) = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val bodyClosed = AtomicBoolean(false)
        val source = object : Source {
            var first = true
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (first) {
                    first = false
                    sink.writeUtf8("partial")
                    return 7L
                }
                entered.countDown()
                if (!release.await(5, TimeUnit.SECONDS)) throw IOException("body read was not cancelled")
                throw IOException("cancelled body")
            }
            override fun timeout() = Timeout.NONE
            override fun close() { bodyClosed.set(true); release.countDown() }
        }.buffer()
        val request = Request.Builder().url(URL).build()
        val call = TestCall(request, onCancel = { release.countDown() }) {
            if (!blockInBody) {
                entered.countDown()
                if (!release.await(5, TimeUnit.SECONDS)) throw IOException("execute was not cancelled")
                throw IOException("cancelled execute")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body(source, -1L)).build()
        }
        val downloader = ProgressDownloader(temporary.root, Call.Factory { call })
        val pending = async(Dispatchers.IO) { downloader.download(URL, NAME) }
        try {
            assertTrue("download did not enter blocking call", entered.await(5, TimeUnit.SECONDS))
            pending.cancel()
            withTimeout(2_000) { pending.join() }
            assertTrue(pending.isCancelled)
            assertTrue(call.isCanceled())
            if (blockInBody) {
                assertTrue(bodyClosed.get())
                assertArrayEquals("partial".toByteArray(), File(temporary.root, NAME).readBytes())
            } else {
                assertFalse(File(temporary.root, NAME).exists())
            }
        } finally {
            release.countDown()
            pending.cancelAndJoin()
            source.close()
        }
    }

    private fun partial(size: Int) = File(temporary.root, NAME).apply { writeBytes(ByteArray(size) { 1 }) }

    private fun downloader(vararg responses: (Request) -> Response): ProgressDownloader {
        val remaining = ArrayDeque(responses.toList())
        return ProgressDownloader(temporary.root, Call.Factory { request ->
            val next = remaining.removeFirst()
            TestCall(request) { next(request) }
        })
    }

    private fun response(
        request: Request,
        code: Int,
        bytes: ByteArray,
        contentRange: String? = null,
        contentLength: Long = bytes.size.toLong(),
    ) = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("test")
        .apply { if (contentRange != null) header("Content-Range", contentRange) }
        .body(body(Buffer().write(bytes), contentLength)).build()

    private fun body(source: BufferedSource, length: Long) = object : ResponseBody() {
        override fun contentType(): MediaType? = null
        override fun contentLength() = length
        override fun source() = source
    }

    private class TestCall(
        private val originalRequest: Request,
        private val onCancel: () -> Unit = {},
        private val respond: () -> Response,
    ) : Call by OkHttpClient().newCall(originalRequest) {
        @Volatile private var executed = false
        @Volatile private var cancelled = false
        override fun request() = originalRequest
        override fun execute(): Response { executed = true; return respond() }
        override fun enqueue(responseCallback: Callback): Unit = error("not used")
        override fun cancel() { cancelled = true; onCancel() }
        override fun isExecuted() = executed
        override fun isCanceled() = cancelled
        override fun timeout() = Timeout.NONE
        override fun clone(): Call = TestCall(originalRequest, onCancel, respond)
    }

    private companion object {
        const val URL = "https://example.com/image"
        const val NAME = "image.jpg.part"
    }
}
