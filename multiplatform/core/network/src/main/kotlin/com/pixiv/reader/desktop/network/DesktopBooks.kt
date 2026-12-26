package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.novel.optionalNovelImage
import com.pixiv.reader.core.network.novel.parseOnlineNovel
import com.pixiv.reader.core.network.novel.resolvePixivImages
import com.pixiv.reader.core.novel.parser.decodeDocumentText
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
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
    private class CachedBook(val book: Book, val web: RequestLifetime?)
    private val recent = ChapterCache<CachedBook>(4)

    override suspend fun read(id: Long, source: String, conversion: Int): Book {
        if (source.isNotEmpty()) return withContext(Dispatchers.IO) {
            check(connection.currentAccount())
            convert(local(File(source)) { ensureActive() }, conversion).also { check(connection.currentAccount()) }
        }
        return connection.request {
            require(id > 0)
            val chapter = recent[id] ?: withContext(Dispatchers.IO) { online(id) }.also { loaded ->
                connection.requireCurrent()
                recent.put(id, loaded) { connection.isCurrent() && loaded.web?.active != false }
            }
            val book = withContext(Dispatchers.IO) { convert(chapter.book, conversion) }
            check(chapter.web?.active != false)
            book
        }
    }

    private suspend fun convert(book: Book, conversion: Int): Book {
        check(book.document.blocks.isNotEmpty())
        if (conversion !in 1..2) return book
        val context = currentCoroutineContext()
        return book.copy(document = book.document.convertScript(conversion) { context.ensureActive() })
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
        val document = when (file.extension.lowercase()) {
            "epub" -> EpubNovelParser.parse(file, TEXT_LIMIT.toLong(), checkActive)
            "md", "markdown" -> MarkdownNovelParser.parse(decodeDocumentText(bytes()), imagesAsText = true)
            "txt" -> TxtNovelParser.parse(decodeDocumentText(bytes()))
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
        return Book(file.nameWithoutExtension, "", requireNotNull(document))
    }

    private suspend fun online(novelId: Long): CachedBook {
        val detail = clients.appApi.getNovel(novelId).novel
        val html = clients.appApi.getNovelHtml(novelId).use { body ->
            val bytes = body.byteStream().readNBytes(TEXT_LIMIT + 1)
            require(bytes.size <= TEXT_LIMIT)
            bytes.decodeToString()
        }
        val site = connection.web
        val uploaded = html.contains("[uploadedimage:")
        val images = if (uploaded) site.request { optionalNovelImage { api.getNovelWeb(novelId).body } } else null
        val parsed = parseOnlineNovel(html, images?.textEmbeddedImages)
        val embedded = parsed.blocks.any { it is NovelBlock.Image && it.url.startsWith("pixivimage:") }
        val document = if (embedded) site.request {
            resolvePixivImages(
                parsed,
                web = { optionalNovelImage { api.getWebIllust(it).body } },
                detail = { optionalNovelImage { clients.appApi.getIllust(it).illust } },
            )
        } else parsed
        val book = Book(detail?.title.orEmpty(), detail?.user?.name.orEmpty(), document,
            detail?.series?.id, detail?.image_urls?.medium, detail?.work())
        // 只有使用过网页接口的插图解析结果随 Pixiv Cookie 失效，纯文本章节继续复用。
        return CachedBook(book, site.lifetime.takeIf { uploaded || embedded })
    }
}
