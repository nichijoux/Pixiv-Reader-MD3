package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.model.assignCharRanges
import com.pixiv.reader.core.novel.model.buildFullText
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CancellationException
import java.net.URLDecoder
import java.util.zip.ZipFile
import org.jsoup.Jsoup

/**
 * EPUB 解析：解压 zip → container.xml → content.opf（manifest/spine）→ 按 spine 顺序读章节 xhtml，
 * 提取段落/标题/引用/分隔线；正文插图（img）跳过，文本为主。
 */
object EpubNovelParser {

    /** 文件损坏、缺少 OPF 或无有效正文块时返回 null。 */
    fun parse(
        file: File,
        maxTextBytes: Long = Long.MAX_VALUE,
        checkActive: () -> Unit = {},
    ): NovelDocument? = try {
        ZipFile(file).use { zip -> parseEntries(Archive(zip, maxTextBytes, checkActive)) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // 仅计入真正解压的容器、目录和章节；封面与插图不参与预算，也不信任 ZIP 声明的长度。
    private class Archive(
        private val zip: ZipFile,
        private var remaining: Long,
        val checkActive: () -> Unit,
    ) {
        fun readEntry(path: String): ByteArray? {
            checkActive()
            val entry = zip.getEntry(path) ?: return null
            require(entry.size <= remaining)
            return zip.getInputStream(entry).use { input ->
                val result = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    checkActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    remaining -= count
                    require(remaining >= 0)
                    result.write(buffer, 0, count)
                }
                result.toByteArray()
            }
        }
    }

    private fun parseEntries(entries: Archive): NovelDocument? {
        val containerXml = entries.readEntry("META-INF/container.xml")?.toString(Charsets.UTF_8)
            ?: return null
        val opfPath = Jsoup.parse(containerXml).select("rootfile").attr("full-path").trimStart('/')
        val opfBytes = findZipEntry(entries, opfPath) ?: return null
        val opfDoc = Jsoup.parse(opfBytes.toString(Charsets.UTF_8))
        val baseDir = opfPath.substringBeforeLast('/', "")
        val manifest = opfDoc.select("manifest item").associate { item ->
            item.attr("id") to item.attr("href")
        }
        val spine = opfDoc.select("spine itemref").mapNotNull { item ->
            manifest[item.attr("idref")]
        }

        val blocks = mutableListOf<NovelBlock>()
        spine.forEach { href ->
            entries.checkActive()
            val chapterBytes = findChapterEntry(entries, baseDir, href) ?: return@forEach
            val doc = Jsoup.parse(chapterBytes.toString(Charsets.UTF_8))
            val body = doc.body()
            body.select("p, h1, h2, h3, h4, h5, h6, blockquote, hr").forEach { el ->
                // blockquote 内部嵌套的 p 已包含在 blockquote 文本中，跳过避免重复成段。
                if (el.tagName() == "p" && el.parents().any { it.tagName() == "blockquote" }) {
                    return@forEach
                }
                when (el.tagName()) {
                    "p" -> blocks.add(NovelBlock.Paragraph(el.text()))
                    "blockquote" -> blocks.add(NovelBlock.Quote(el.text()))
                    "hr" -> blocks.add(NovelBlock.Separator())
                    else -> {
                        val level = el.tagName().substring(1).toIntOrNull() ?: 2
                        blocks.add(NovelBlock.Heading(el.text(), level.coerceIn(1, 6)))
                    }
                }
            }
        }
        if (blocks.isEmpty()) return null
        val assigned = assignCharRanges(blocks)
        val fullText = buildFullText(assigned)
        return NovelDocument(blocks = assigned, fullText = fullText, textLength = fullText.length)
    }

    /** 根据 OPF 基准目录规范化 `../`、`.` 后查找章节字节（href 可能是 URL 编码）。 */
    private fun findChapterEntry(
        entries: Archive,
        baseDir: String,
        rawHref: String,
    ): ByteArray? {
        val clean = rawHref.substringBefore('#').substringBefore('?').trim()
        if (clean.isEmpty()) return null
        val normalized = normalizeRelativePath(baseDir, clean)
        entries.readEntry(normalized)?.let { return it }
        val decoded = runCatching { URLDecoder.decode(clean, Charsets.UTF_8.name()) }.getOrNull()
        if (decoded != null && decoded != clean) {
            val decodedNormalized = normalizeRelativePath(baseDir, decoded)
            entries.readEntry(decodedNormalized)?.let { return it }
        }
        return null
    }

    /** 兼容前导斜杠或 URL 编码后查 zip 条目。 */
    private fun findZipEntry(entries: Archive, path: String): ByteArray? {
        val clean = path.trimStart('/')
        entries.readEntry(clean)?.let { return it }
        val decoded = runCatching { URLDecoder.decode(clean, Charsets.UTF_8.name()) }.getOrNull() ?: return null
        return entries.readEntry(decoded)
    }

    private fun normalizeRelativePath(baseDir: String, href: String): String {
        val combined = if (baseDir.isBlank() || href.startsWith('/')) href else "$baseDir/$href"
        val stack = ArrayDeque<String>()
        combined.replace('\\', '/').split('/').forEach { segment ->
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }
}
