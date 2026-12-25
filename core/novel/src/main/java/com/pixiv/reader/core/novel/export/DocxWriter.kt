package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val DOCX_CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

private const val DOCX_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

private const val DOCX_STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Title">
    <w:name w:val="Title"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="240" w:after="240"/><w:jc w:val="center"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="36"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="0"/><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="32"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:outlineLvl w:val="1"/><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="28"/></w:rPr>
  </w:style>
</w:styles>"""

private const val DOCUMENT_START = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
 xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
 xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
 xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"
 xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><w:body>"""

// rId1 留给样式。关系按成功图片递增，图文位置仍按原始槽位读取。
fun ExportBook.writeDocx(
    out: OutputStream,
    images: List<ExportImage?> = emptyList(),
    checkActive: () -> Unit = {},
) {
    var nextRelId = 2
    val imageRels = images.map { img -> img?.let { it to "rId${nextRelId++}" } }
    val validImages = imageRels.filterNotNull()
    val imageExtTypes =
        validImages.map { (img, _) -> img.ref.substringAfterLast('.', "") to img.mime }
            .distinctBy { it.first }
            .joinToString("") { (ext, mime) -> """<Default Extension="$ext" ContentType="$mime"/>""" }
    // 图片扩展名 Default 必须紧随其它 Default、插在 Override 之前：
    // OOXML 要求 [Content_Types].xml 中 Default 元素集中在 Override 之前，顺序违规会导致 Word 拒开
    val contentTypes = DOCX_CONTENT_TYPES.replace(
        """<Default Extension="xml" ContentType="application/xml"/>""",
        """<Default Extension="xml" ContentType="application/xml"/>$imageExtTypes"""
    )
    val imageRelsXml = validImages.joinToString("") { (img, relId) ->
        """<Relationship Id="$relId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/${img.ref}"/>"""
    }
    // 图片关系必须写在文档级 document.xml.rels，Word/mammoth 从此解析 r:embed
    val docRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
$imageRelsXml</Relationships>"""
    ZipOutputStream(out).use { zip ->
        zip.writeEntry("[Content_Types].xml", contentTypes)
        zip.writeEntry("_rels/.rels", DOCX_RELS)
        zip.putNextEntry(ZipEntry("word/document.xml"))
        // flush 后 ZIP 还要写关系、样式和图片，不能由字符流关闭底层流。
        val xml = zip.bufferedWriter()
        xml.write(DOCUMENT_START)
        xml.write(docxTitle(title))
        metadata.forEach { xml.write(docxParagraph(it)) }
        var imageIndex = 0
        fun chapter(index: Int, level: Int) {
            val input = chapters[index]
            if (includeChapterTitles) {
                xml.write(docxParagraph(null))
                xml.write(docxChapterTitle(input.title, level))
                xml.write(docxParagraph(null))
            }
            for (block in input.document.blocks) {
                checkActive()
                if (block is NovelBlock.Image) {
                    val entry = imageRels.getOrNull(imageIndex++) ?: continue
                    xml.write(docxImage(entry.first, entry.second))
                } else {
                    xml.write(docxBlock(block))
                }
            }
        }
        buildTocHierarchy().forEach { entry ->
            chapter(entry.sectionIndex - 1, 1)
            entry.children.forEach { (index, _) -> chapter(index - 1, 2) }
        }
        xml.write("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr></w:body></w:document>""")
        xml.flush()
        zip.closeEntry()
        zip.writeEntry("word/_rels/document.xml.rels", docRels)
        zip.writeEntry("word/styles.xml", DOCX_STYLES)
        validImages.forEach { (img, _) ->
            checkActive()
            zip.writeEntry("word/media/${img.ref}", img.bytes)
        }
    }
}

/** 可用页宽 11906 - 1440×2 = 9026 twips（1 twip = 635 EMU），96dpi 下 1px = 9525 EMU。 */
fun docxImage(img: ExportImage, relId: String): String {
    val pxToEmu = 9525L
    val maxCx = 9026L * 635L
    val scale = if (img.width > 0) minOf(1.0, maxCx.toDouble() / (img.width * pxToEmu)) else 1.0
    val cx = (img.width * pxToEmu * scale).toLong().coerceAtLeast(1L)
    val cy = (img.height * pxToEmu * scale).toLong().coerceAtLeast(1L)
    val id = img.ref.substringAfter("image").substringBefore(".")
    return """<w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
            """<wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$id" name="${img.ref}"/>""" +
            """<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:pic><pic:nvPicPr><pic:cNvPr id="$id" name="${img.ref}"/><pic:cNvPicPr/></pic:nvPicPr>""" +
            """<pic:blipFill><a:blip r:embed="$relId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
            """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>""" +
            """</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
}

private fun docxStyledParagraph(style: String, text: String): String =
    """<w:p><w:pPr><w:pStyle w:val="$style"/></w:pPr><w:r><w:t xml:space="preserve">${escapeXml(text)}</w:t></w:r></w:p>"""

private fun docxTitle(text: String): String = docxStyledParagraph("Title", text)

private fun docxChapterTitle(text: String, level: Int): String =
    docxStyledParagraph(if (level <= 1) "Heading1" else "Heading2", text)

private fun docxBlock(block: NovelBlock): String = when (block) {
    is NovelBlock.Paragraph -> docxParagraph(block.text)
    is NovelBlock.Heading -> docxHeading(block.text, block.level)
    is NovelBlock.Quote -> docxParagraph(block.text, indent = true)
    is NovelBlock.Image -> ""
    is NovelBlock.Separator -> docxParagraph(null)
}

/** 字号单位为 OOXML half-points（36=18pt / 32=16pt / 28=14pt）。 */
fun docxHeading(text: String, level: Int): String {
    val size = when (level) {
        1 -> 36
        2 -> 32
        else -> 28
    }
    return """<w:p><w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val="$size"/></w:rPr><w:t xml:space="preserve">${escapeXml(text)}</w:t></w:r></w:p>"""
}

private fun docxParagraph(
    content: String?,
    bold: Boolean = false,
    indent: Boolean = false
): String {
    if (content.isNullOrBlank()) return "<w:p/>"
    val pPr = if (indent) "<w:pPr><w:ind w:left=\"720\"/></w:pPr>" else ""
    val rPr = if (bold) "<w:rPr><w:b/></w:rPr>" else ""
    return "<w:p>$pPr<w:r>$rPr<w:t xml:space=\"preserve\">${escapeXml(content)}</w:t></w:r></w:p>"
}
