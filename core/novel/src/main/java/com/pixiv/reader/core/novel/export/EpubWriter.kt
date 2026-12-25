package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val CONTAINER_XML = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""

suspend fun ExportBook.writeEpub(
    out: OutputStream,
    css: String,
    checkActive: () -> Unit = {},
    writeImages: suspend (ZipOutputStream) -> List<EpubImageRef>,
) {
    ZipOutputStream(out).use { zip ->
        // EPUB 规范：mimetype 必须是第一个条目且不压缩（STORED）
        val mimetypeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
        zip.putNextEntry(
            ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetypeBytes.size.toLong()
                crc = crc32(mimetypeBytes)
            },
        )
        zip.write(mimetypeBytes)
        zip.closeEntry()

        zip.writeEntry("META-INF/container.xml", CONTAINER_XML)
        val images = writeImages(zip)
        checkActive()
        val toc = buildTocHierarchy()
        zip.writeEntry("OEBPS/content.opf", buildOpf(images))
        zip.writeEntry("OEBPS/nav.xhtml", buildNav(toc))
        zip.writeEntry("OEBPS/toc.ncx", buildNcx(toc))
        zip.writeEntry("OEBPS/Styles/Main.css", css)
        zip.writeEntry("OEBPS/Text/Section0.xhtml", buildTitlePage())
        val imageRefs = HashMap<String, String>(images.size)
        for (image in images) {
            val key = image.name.substringBefore('.', missingDelimiterValue = "")
            if (key.isNotEmpty()) imageRefs.putIfAbsent(key, image.name)
        }
        chapters.forEachIndexed { index, chapter ->
            checkActive()
            zip.writeEntry(
                "OEBPS/Text/Section${index + 1}.xhtml",
                buildChapterXhtml(chapter, chapterIndex = index, imageRefs = imageRefs),
            )
        }
    }
}

private fun ExportBook.buildOpf(images: List<EpubImageRef>): String {
    val manifest = buildString {
        append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
        append("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")
        append("""<item id="Main.css" href="Styles/Main.css" media-type="text/css"/>""")
        append("""<item id="Section0.xhtml" href="Text/Section0.xhtml" media-type="application/xhtml+xml"/>""")
        chapters.forEachIndexed { index, _ ->
            append("""<item id="Section${index + 1}.xhtml" href="Text/Section${index + 1}.xhtml" media-type="application/xhtml+xml"/>""")
        }
        images.forEach { img ->
            val props = if (img.name.startsWith("cover.")) " properties=\"cover-image\"" else ""
            append("""<item id="${img.name}" href="Images/${img.name}" media-type="${img.mime}"$props/>""")
        }
    }
    val spine = buildString {
        append("""<itemref idref="Section0.xhtml"/>""")
        chapters.forEachIndexed { index, _ -> append("""<itemref idref="Section${index + 1}.xhtml"/>""") }
    }
    return """<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="uid">pixiv-novel-$id</dc:identifier>
<dc:title>${escapeXml(title)}</dc:title>
<dc:creator>${escapeXml(author)}</dc:creator>
<dc:language>zh-CN</dc:language>
<meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>
</metadata>
<manifest>$manifest</manifest>
<spine toc="ncx">$spine</spine>
</package>"""
}

private fun buildNav(toc: List<TocEntry>): String {
    val items = toc.joinToString("\n") { entry ->
        if (entry.isVolume) {
            """<li><a href="Text/Section${entry.sectionIndex}.xhtml">${escapeXml(entry.title)}</a>
<ol>
${
                entry.children.joinToString("\n") { (idx, title) ->
                    """<li><a href="Text/Section$idx.xhtml">${escapeXml(title)}</a></li>"""
                }
            }
</ol>
</li>"""
        } else {
            """<li><a href="Text/Section${entry.sectionIndex}.xhtml">${escapeXml(entry.title)}</a></li>"""
        }
    }
    return """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>目录</title></head>
<body>
<nav epub:type="toc">
<h1>目录</h1>
<ol>
$items
</ol>
</nav>
</body>
</html>"""
}

private fun ExportBook.buildNcx(toc: List<TocEntry>): String {
    val bookTitle = escapeXml(title)
    val navMap = buildString {
        var order = 0
        fun appendNavPoint(indent: String, title: String, sectionIndex: Int, close: Boolean = true) {
            val id = ++order
            append("$indent<navPoint id=\"navPoint-$id\" playOrder=\"$id\">\n")
            append("$indent  <navLabel>\n")
            append("$indent    <text>${escapeXml(title)}</text>\n")
            append("$indent  </navLabel>\n")
            append("$indent  <content src=\"Text/Section$sectionIndex.xhtml\"/>\n")
            if (close) append("$indent</navPoint>\n")
        }
        toc.forEach { entry ->
            if (entry.isVolume) {
                appendNavPoint("    ", entry.title, entry.sectionIndex, close = false)
                entry.children.forEach { (idx, title) -> appendNavPoint("      ", title, idx) }
                append("    </navPoint>\n")
            } else {
                appendNavPoint("    ", entry.title, entry.sectionIndex)
            }
        }
    }
    return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE ncx PUBLIC "-//NISO//DTD ncx 2005-1//EN" "http://www.daisy.org/z3986/2005/ncx-2005-1.dtd">
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head>
    <meta name="dtb:uid" content="pixiv-novel-$id"/>
    <meta name="dtb:depth" content="${if (toc.any { it.children.isNotEmpty() }) 2 else 1}"/>
    <meta name="dtb:totalPageCount" content="0"/>
    <meta name="dtb:maxPageNumber" content="0"/>
  </head>
  <docTitle>
    <text>$bookTitle</text>
  </docTitle>
  <navMap>
$navMap  </navMap>
</ncx>"""
}

private fun ExportBook.buildTitlePage(): String {
    val title = escapeXml(this.title)
    val author = escapeXml(this.author)
    val authorLine =
        if (author.isBlank()) "" else """<p class="Title-center Title-color">$author</p>"""
    return """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>$title</title>
<link href="../Styles/Main.css" type="text/css" rel="stylesheet"/>
</head>
<body>
<h1>$title</h1>
$authorLine
</body>
</html>"""
}

private fun buildChapterXhtml(
    chapter: ExportChapter,
    chapterIndex: Int,
    imageRefs: Map<String, String>,
): String {
    val rawTitle = chapter.title
    val chapterNum = extractChapterPrefix(rawTitle)
    val chapterText = rawTitle.removePrefix(chapterNum.orEmpty()).trim()
    val showBadge = chapterNum != null && chapterText.isNotBlank()
    val title = escapeXml(rawTitle)
    val body = buildString {
        append("<h1 class=\"Title-center\">")
        if (showBadge) {
            append("<span class=\"Title-num\">${escapeXml(chapterNum)}</span><br/>")
        }
        append("<span class=\"Title-text\">${escapeXml(if (showBadge) chapterText else rawTitle)}</span>")
        append("</h1>\n")
        var imgIndex = 0
        chapter.document.blocks.forEach { block ->
            when (block) {
                // CSS text-indent:2em 已承担缩进，去除首部全角空格避免双重缩进
                is NovelBlock.Paragraph -> append("<p>${escapeXml(block.text.trimStart())}</p>\n")
                is NovelBlock.Heading -> {
                    val level = block.level.coerceIn(2, 6)
                    append("<h$level>${escapeXml(block.text)}</h$level>\n")
                }

                is NovelBlock.Quote -> append("<blockquote><p>${escapeXml(block.text.trimStart())}</p></blockquote>\n")
                // 样书场景分隔 = 一段破折号 <p>（非 <hr/>）
                is NovelBlock.Separator -> append("<p>${escapeXml(block.symbol)}</p>\n")
                is NovelBlock.Image -> {
                    val ref = imageRefs["img_${chapterIndex}_${imgIndex++}"]
                    if (ref != null) {
                        append(
                            """<div class="Header-image-dk"><img class="width100" src="../Images/$ref" alt="插图"/></div>"""
                        ).append('\n')
                        block.caption?.takeIf { it.isNotBlank() }?.let {
                            append("<p>${escapeXml(it)}</p>\n")
                        }
                    }
                }
            }
        }
    }
    return """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>$title</title>
<link href="../Styles/Main.css" type="text/css" rel="stylesheet"/>
</head>
<body>
$body
</body>
</html>"""
}
