package com.pixiv.reader.app

import android.content.res.AssetManager
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import org.tukaani.xz.SingleXZInputStream

internal object PdfAssets {
    private const val MAPS = "com/tom_roush/fontbox/resources/cmap/"
    private const val CJK = "pdf_fonts/DroidSansFallbackFull"

    @JvmStatic
    fun open(assets: AssetManager, path: String): InputStream = open(path, assets::open)

    internal inline fun open(path: String, source: (String) -> InputStream): InputStream {
        if (path == "$CJK.ttf") {
            val stream = source("$CJK.delta")
            try {
                return FontStream(DataInputStream(stream))
            } catch (e: Exception) {
                stream.close()
                throw e
            }
        }
        if (!path.startsWith(MAPS) || path == "${MAPS}Identity-H" || path == "${MAPS}Identity-V") {
            return source(path)
        }
        return source("${MAPS}maps.xz").use { readMap(it, path.removePrefix(MAPS)) }
    }

    // 只为命中的映射分配缓冲，返回前关闭解码器。每个请求独立读取，避免并发导出共用游标。
    internal fun readMap(archive: InputStream, name: String): InputStream {
        DataInputStream(SingleXZInputStream(archive.buffered(), 4096)).use { data ->
            repeat(data.readInt()) {
                val entry = data.readUTF()
                val size = data.readInt()
                if (entry == name) return ByteArrayInputStream(ByteArray(size).also(data::readFully))
                if (data.skipBytes(size) != size) throw java.io.EOFException()
            }
        }
        throw FileNotFoundException(name)
    }

    // PDFBox 按 available() 预分配字体缓冲。在原读缓冲内还原偏移，不复制整份字体。
    internal class FontStream(private val input: DataInputStream) : InputStream() {
        private val start = input.readInt()
        private val end = input.readInt()
        private var position = 0
        private val previous = ByteArray(4)

        override fun available() = input.available()
        override fun close() = input.close()

        override fun read(): Int {
            val byte = input.read()
            if (byte == -1) return -1
            val index = position++
            if (index !in start until end) return byte
            val slot = index and 3
            previous[slot] = (byte + previous[slot]).toByte()
            return previous[slot].toInt() and 255
        }

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            val count = input.read(bytes, offset, length)
            if (count <= 0) return count
            for (index in maxOf(position, start) until minOf(position + count, end)) {
                val i = offset + (index - position)
                val slot = index and 3
                previous[slot] = (bytes[i] + previous[slot]).toByte()
                bytes[i] = previous[slot]
            }
            position += count
            return count
        }
    }
}
