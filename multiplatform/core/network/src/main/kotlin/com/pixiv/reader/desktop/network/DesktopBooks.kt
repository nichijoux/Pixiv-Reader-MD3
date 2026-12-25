package com.pixiv.reader.desktop.network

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
import com.pixiv.reader.core.novel.util.ChineseScriptConverter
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
    private val recent = LinkedHashMap<Long, CachedBook>(4, 0.75f, true)

    override suspend fun read(id: Long, source: String, conversion: Int): Book {
        if (source.isNotEmpty()) return withContext(Dispatchers.IO) {
            check(connection.currentAccount())
            convert(local(File(source)) { ensureActive() }, conversion).also { check(connection.currentAccount()) }
        }
        return connection.request {
            require(id > 0)
            val cached = synchronized(recent) { recent[id]?.takeUnless { it.web?.active == false } }
            val chapter = cached ?: withContext(Dispatchers.IO) { online(id) }.also {
                connection.requireCurrent()
                if (it.web?.active != false) synchronized(recent) {
                    recent[id] = it
                    while (recent.size > 4) recent.remove(recent.keys.first())
                }
            }
            val book = withContext(Dispatchers.IO) { convert(chapter.book, conversion) }
            check(chapter.web?.active != false)
            book
        }
    }

    private suspend fun convert(book: Book, conversion: Int): Book {
        check(book.document.blocks.isNotEmpty())
        if (conversion !in 1..2) return book
        fun convert(text: String) = if (conversion == 1) ChineseScriptConverter.toTraditional(text)
            else ChineseScriptConverter.toSimplified(text)
        // 保留原文与字符区间，字号、简繁和分栏变化仅影响展示。
        val blocks = book.document.blocks.map {
            currentCoroutineContext().ensureActive()
            when (it) {
                is NovelBlock.Paragraph -> it.copy(text = convert(it.text))
                is NovelBlock.Heading -> it.copy(text = convert(it.text))
                is NovelBlock.Quote -> it.copy(text = convert(it.text))
                else -> it
            }
        }
        return book.copy(document = book.document.copy(blocks = blocks))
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
