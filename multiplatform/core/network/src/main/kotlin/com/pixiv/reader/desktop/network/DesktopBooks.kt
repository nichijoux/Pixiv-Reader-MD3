package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.novel.book
import com.pixiv.reader.core.network.novel.readOnlineNovel
import com.pixiv.reader.core.novel.parser.parseDocumentText
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.NovelParser
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import com.pixiv.reader.core.novel.util.ChapterCache
import com.pixiv.reader.core.novel.util.convertScript
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.BookSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

private const val TEXT_LIMIT = 32 * 1024 * 1024

internal class DesktopBooks(private val connection: DesktopConnection) : BookSource {
    private val clients = connection.clients
    private class CachedBook(val book: Book, val current: () -> Boolean)
    private val recent = ChapterCache<CachedBook>(4)

    override suspend fun read(id: Long, source: String, conversion: Int): Book {
        if (source.isNotEmpty()) return withContext(Dispatchers.IO) {
            check(connection.currentAccount())
            convert(local(File(source)) { ensureActive() }, conversion).also { check(connection.currentAccount()) }
        }
        return connection.request {
            require(id > 0)
            val chapter = requireNotNull(recent.load(id, { it.current() }, ::online))
            val book = withContext(Dispatchers.IO) { convert(chapter.book, conversion) }
            check(chapter.current())
            book
        }
    }

    override fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit) =
        document.convertScript(mode, checkActive)

    private suspend fun convert(book: Book, conversion: Int): Book {
        check(book.document.blocks.isNotEmpty())
        if (conversion !in 1..2) return book
        val context = currentCoroutineContext()
        return book.copy(document = convert(book.document, conversion) { context.ensureActive() })
    }

    private fun local(file: File, checkActive: () -> Unit): Book {
        require(file.isFile)
        fun bytes(): ByteArray {
            require(file.length() <= TEXT_LIMIT)
            val bytes = file.inputStream().use { it.readNBytes(TEXT_LIMIT + 1) }
            require(bytes.size <= TEXT_LIMIT)
            checkActive()
            return bytes
        }
        fun text() = bytes().decodeToString().removePrefix("\uFEFF")
        val document = when (val extension = file.extension.lowercase()) {
            "epub" -> EpubNovelParser.parse(file, TEXT_LIMIT.toLong(), checkActive)
            "md", "markdown", "txt" -> parseDocumentText(bytes(), extension != "txt", checkActive)
            "html", "htm" -> NovelParser.parse(text())
            "pixiv" -> NovelDocumentCodec.decode(text())
            "docx" -> ZipFile(file).use { zip ->
                val entry = requireNotNull(zip.getEntry("word/document.xml"))
                val bytes = zip.getInputStream(entry).use { it.readNBytes(TEXT_LIMIT + 1) }
                require(bytes.size <= TEXT_LIMIT)
                val xml = Jsoup.parse(bytes.decodeToString(), "", Parser.xmlParser())
                TxtNovelParser.parse(xml.getElementsByTag("w:p").joinToString("\n") { element ->
                    checkActive()
                    element.getElementsByTag("w:t").joinToString("") { it.wholeText() }
                })
            }
            else -> throw IllegalArgumentException("Unsupported document")
        }
        return Book(file.nameWithoutExtension, "", requireNotNull(document), sourceKey = file.path)
    }

    private suspend fun online(novelId: Long): CachedBook {
        val site = connection.web
        val loaded = clients.appApi.readOnlineNovel(
            novelId, connection::isCurrent, { site.lifetime.active },
            readHtml = { body ->
                val bytes = body.byteStream().readNBytes(TEXT_LIMIT + 1)
                require(bytes.size <= TEXT_LIMIT)
                bytes.decodeToString()
            },
            withSite = { block -> site.request { block(api) } },
        )
        return CachedBook(loaded.novel.book(loaded.document), loaded.current)
    }
}
