package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock

/** [width]/[height] 仅 DOCX 按页宽缩放使用，EPUB/Markdown 传 0。 */
data class ExportImage(
    val ref: String,
    val bytes: ByteArray,
    val mime: String = "image/jpeg",
    val width: Int = 0,
    val height: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExportImage) return false

        if (width != other.width) return false
        if (height != other.height) return false
        if (ref != other.ref) return false
        if (!bytes.contentEquals(other.bytes)) return false
        if (mime != other.mime) return false

        return true
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + ref.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + mime.hashCode()
        return result
    }
}

data class EpubImageRef(val name: String, val mime: String)

data class EpubImageSource(val url: String, val image: EpubImageRef)

fun imageReference(name: String, url: String, jpegExtension: String = "jpg"): EpubImageRef {
    val mime = mimeFromUrl(url)
    val extension = if (mime == "image/jpeg") jpegExtension else mime.substringAfter('/')
    return EpubImageRef("$name.$extension", mime)
}

// 章节和块的原始位置决定名字，失败的图也要消耗一个槽位。
fun ExportBook.illustrations(jpegExtension: String = "jpg"): List<EpubImageSource?> = buildList {
    chapters.forEachIndexed { chapterIndex, chapter ->
        var index = 0
        for (block in chapter.document.blocks) {
            if (block !is NovelBlock.Image) continue
            val url = block.url
            val key = "img_${chapterIndex}_${index++}"
            if (url.isBlank() || url.startsWith("pixivimage:") || url.startsWith("uploadedimage:")) add(null)
            else add(EpubImageSource(url, imageReference(key, url, jpegExtension)))
        }
    }
}

suspend fun ExportBook.loadImages(
    epub: Boolean = false,
    maxPixels: Long = Long.MAX_VALUE,
    jpegExtension: String = "jpg",
    numberMissing: Boolean = false,
    read: suspend (String) -> ByteArray?,
): List<ExportImage?> = loadImages(epub, maxPixels, jpegExtension, numberMissing, Long.MAX_VALUE) { url, _ -> read(url) }

suspend fun ExportBook.loadImages(
    epub: Boolean,
    maxPixels: Long,
    jpegExtension: String,
    numberMissing: Boolean,
    maxBytes: Long,
    read: suspend (url: String, remaining: Int) -> ByteArray?,
): List<ExportImage?> {
    // 只在本次写出内复用同一完整 URL 的有效图片。每个槽位独立编号并扣减预算，缺图或损坏时允许后续重试。
    val loaded = mutableMapOf<String, ExportImage>()
    var remaining = maxBytes
    // 历史 DOCX 引用有两套编号，移动端只编号成功的图，桌面按原槽位编号。
    var sequence = 0
    fun name(index: Int, ref: EpubImageRef): String {
        if (epub) return ref.name
        val number = if (numberMissing) index + 1 else ++sequence
        return "image$number.${ref.name.substringAfterLast('.')}"
    }
    return illustrations(jpegExtension).mapIndexed { index, source ->
        if (source == null || remaining <= 0) return@mapIndexed null
        val cached = loaded[source.url]
        val bytes = cached?.bytes ?: read(source.url, remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            ?: return@mapIndexed null
        if (bytes.size > remaining) return@mapIndexed null
        remaining -= bytes.size
        if (cached != null) return@mapIndexed cached.copy(ref = name(index, source.image))
        val (width, height) = imageDimensions(bytes) ?: return@mapIndexed null
        if (width.toLong() * height > maxPixels) return@mapIndexed null
        ExportImage(name(index, source.image), bytes, source.image.mime, width, height).also { loaded[source.url] = it }
    }
}

/** 纯字节头解析 PNG/JPEG/WebP 宽高，避免依赖 Android BitmapFactory 以保持 JVM 可测。 */
fun imageDimensions(bytes: ByteArray): Pair<Int, Int>? {
    val isPng = bytes.size >= 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
    if (isPng) {
        // PNG: 8 字节签名 + IHDR 数据块（宽高 @16..23，big-endian）
        val w = bigEndian4(bytes, 16)
        val h = bigEndian4(bytes, 20)
        return if (w > 0 && h > 0) w to h else null
    }
    val isJpeg = bytes.size >= 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
    if (isJpeg) return jpegDimensions(bytes)
    return webpDimensions(bytes)
}

private fun webpDimensions(bytes: ByteArray): Pair<Int, Int>? {
    if (bytes.size < 30) return null
    val isRiff = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
    val isWebp = bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
    if (!isRiff || !isWebp) return null
    val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
    val dims = when (chunk) {
        // 有损 VP8 关键帧：chunk body 偏移 20 起为 3 字节帧标签，随后 3 字节起始码 9D 01 2A，后接小端 14 位宽高。
        "VP8 " -> {
            if (bytes[23] != 0x9D.toByte() || bytes[24] != 0x01.toByte() || bytes[25] != 0x2A.toByte()) {
                return null
            }
            val w = littleEndian(bytes, 26, 2) and 0x3FFF
            val h = littleEndian(bytes, 28, 2) and 0x3FFF
            w to h
        }
        // 无损 VP8L：偏移 20 固定标志 0x2F，偏移 21..24 小端 32 位内依次打包 14 位 (width-1) 与 (height-1)。
        "VP8L" -> {
            if (bytes[20] != 0x2F.toByte()) return null
            val bits = littleEndian(bytes, 21, 4)
            val w = (bits and 0x3FFF) + 1
            val h = ((bits ushr 14) and 0x3FFF) + 1
            w to h
        }
        // 扩展 VP8X：偏移 24..26 为 24 位小端 (width-1)，偏移 27..29 为 24 位小端 (height-1)。
        "VP8X" -> {
            val w = littleEndian(bytes, 24, 3) + 1
            val h = littleEndian(bytes, 27, 3) + 1
            w to h
        }
        else -> return null
    }
    return if (dims.first > 0 && dims.second > 0) dims else null
}

private fun littleEndian(bytes: ByteArray, offset: Int, count: Int): Int {
    var result = 0
    for (i in 0 until count) {
        result = result or ((bytes[offset + i].toInt() and 0xFF) shl (i * 8))
    }
    return result
}

private fun bigEndian4(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

private fun jpegDimensions(bytes: ByteArray): Pair<Int, Int>? {
    var i = 2
    while (i + 9 < bytes.size) {
        if (bytes[i].toInt() and 0xFF != 0xFF) {
            i++
            continue
        }
        val marker = bytes[i + 1].toInt() and 0xFF
        // 无长度段标记：SOI / TEM / RSTn
        if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) {
            i += 2
            continue
        }
        val segLen = ((bytes[i + 2].toInt() and 0xFF) shl 8) or (bytes[i + 3].toInt() and 0xFF)
        if (segLen < 2) return null
        // SOF0-15（排除 DHT=C4 / JPG=C8 / DAC=CC）
        if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
            val h = ((bytes[i + 5].toInt() and 0xFF) shl 8) or (bytes[i + 6].toInt() and 0xFF)
            val w = ((bytes[i + 7].toInt() and 0xFF) shl 8) or (bytes[i + 8].toInt() and 0xFF)
            return if (w > 0 && h > 0) w to h else null
        }
        i += 2 + segLen
    }
    return null
}

fun mimeFromUrl(url: String): String =
    when (url.substringBefore('?').substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
