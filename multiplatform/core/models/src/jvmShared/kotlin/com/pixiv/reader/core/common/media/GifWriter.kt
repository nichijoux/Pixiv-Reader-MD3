package com.pixiv.reader.core.common.media

import java.io.File
import java.io.OutputStream
import java.util.PriorityQueue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class GifPixels(val width: Int, val height: Int, val alpha: Boolean = false) {
    init {
        require(width in 1..65535 && height in 1..65535 && width.toLong() * height <= ANIMATION_FRAME_PIXELS)
    }

    val argb = IntArray(width * height)
}

/** 上游只解码当前帧。写完索引后不再持有像素引用，下一帧可复用同一缓冲区。 */
object GifWriter {
    private const val PALETTE_SIZE = 256
    private const val RGB555_SIZE = 32 * 32 * 32
    private const val LZW_MAX_BITS = 12
    private const val LZW_MAX_TABLE_SIZE = 1 shl LZW_MAX_BITS
    private const val HASH_BITS = 13

    suspend fun write(
        file: File,
        delaysMs: IntArray,
        onProgress: suspend (Int, Int) -> Unit,
        frameAt: (Int) -> GifPixels,
    ) {
        file.outputStream().buffered(64 * 1024).use { out ->
            encodePixels(delaysMs, frameAt, out, onProgress)
        }
    }

    suspend fun encodePixels(
        delaysMs: IntArray,
        frameAt: (Int) -> GifPixels,
        out: OutputStream,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        require(delaysMs.isNotEmpty())
        val timeline = FrameTimeline(delaysMs)
        val dictionary = IntArray(1 shl HASH_BITS)
        val quantizer by lazy(LazyThreadSafetyMode.NONE) { Quantizer() }
        var indices = ByteArray(0)
        val context = currentCoroutineContext()
        for (i in delaysMs.indices) {
            context.ensureActive()
            val frame = frameAt(i)
            if (i == 0) {
                writeHeader(out, frame.width, frame.height)
                writeNetscapeLoopExtension(out)
            }
            val argb = frame.argb
            if (indices.size != argb.size) indices = ByteArray(argb.size)
            val transparent = frame.alpha && argb.any { it ushr 24 < 128 }
            val palette = exactPalette(argb, indices, transparent) ?: quantizer.palette(argb, indices, transparent)
            context.ensureActive()
            writeGraphicControlExtension(out, timeline.gifCentiseconds(i), transparent)
            writeImageDescriptor(out, frame.width, frame.height)
            out.write(palette)
            writeLzwImageData(out, indices, dictionary)
            onProgress(i + 1, delaysMs.size)
        }
        context.ensureActive()
        out.write(0x3B)
        out.flush()
    }

    // 少色帧直接保存精确色值，避免把接近的纯色先合并到同一个 RGB555 桶。
    private fun exactPalette(argb: IntArray, indices: ByteArray, transparent: Boolean): ByteArray? {
        val colors = IntArray(512) { -1 }
        val lookup = ByteArray(colors.size)
        val palette = ByteArray(PALETTE_SIZE * 3)
        var count = if (transparent) 1 else 0
        for (i in argb.indices) {
            val pixel = argb[i]
            if (transparent && pixel ushr 24 < 128) {
                indices[i] = 0
                continue
            }
            val rgb = pixel and 0xffffff
            var slot = (rgb * 0x9e3779b9.toInt()) ushr 23
            while (colors[slot] >= 0 && colors[slot] != rgb) slot = (slot + 1) and 511
            if (colors[slot] < 0) {
                if (count == PALETTE_SIZE) return null
                colors[slot] = rgb
                palette[count * 3] = (rgb ushr 16).toByte()
                palette[count * 3 + 1] = (rgb ushr 8).toByte()
                palette[count * 3 + 2] = rgb.toByte()
                lookup[slot] = count.toByte()
                count++
            }
            indices[i] = lookup[slot]
        }
        return palette
    }

    private fun writeHeader(out: OutputStream, width: Int, height: Int) {
        out.write('G'.code)
        out.write('I'.code)
        out.write('F'.code)
        out.write('8'.code)
        out.write('9'.code)
        out.write('a'.code)
        writeLe16(out, width)
        writeLe16(out, height)
        // 无全局色表（每帧自带 256 色局部色表），颜色分辨率 8 bit
        out.write(0x70)
        out.write(0)
        out.write(0)
    }

    private fun writeNetscapeLoopExtension(out: OutputStream) {
        out.write(0x21)
        out.write(0xFF)
        out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3)
        out.write(1)
        writeLe16(out, 0)
        out.write(0)
    }

    private fun writeGraphicControlExtension(out: OutputStream, delayCs: Int, transparent: Boolean) {
        out.write(0x21)
        out.write(0xF9)
        out.write(4)
        // 透明帧保留索引 0，仍沿用上一帧画布。
        out.write(if (transparent) 0x05 else 0x04)
        writeLe16(out, delayCs)
        out.write(0)
        out.write(0)
    }

    private fun writeImageDescriptor(out: OutputStream, width: Int, height: Int) {
        out.write(0x2C)
        writeLe16(out, 0)
        writeLe16(out, 0)
        writeLe16(out, width)
        writeLe16(out, height)
        // 每帧都携带独立的 256 色表。
        out.write(0x87)
    }

    private fun writeLe16(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    // 只有超过精确调色板容量时才创建。帧之间复用 RGB555 缓冲区，查找表仅读取当前直方图出现的颜色。
    private class Quantizer {
        private val hist = IntArray(RGB555_SIZE)
        private val colors = IntArray(RGB555_SIZE)
        private val temp = IntArray(RGB555_SIZE)
        private val offsets = IntArray(32)
        private val lookup = ByteArray(RGB555_SIZE)

        private fun rgb555(pixel: Int) =
            ((pixel ushr 9) and 0x7c00) or ((pixel ushr 6) and 0x3e0) or ((pixel ushr 3) and 0x1f)

        fun palette(argb: IntArray, outIndices: ByteArray, transparent: Boolean): ByteArray {
            hist.fill(0)
            for (pixel in argb) {
                if (transparent && pixel ushr 24 < 128) continue
                hist[rgb555(pixel)]++
            }
            var uniqueCount = 0
            for (code in hist.indices) {
                if (hist[code] > 0) colors[uniqueCount++] = code
            }

            val boxes = PriorityQueue<ColorBox>(PALETTE_SIZE) { a, b -> b.priority.compareTo(a.priority) }
            boxes.add(ColorBox(colors, 0, uniqueCount, hist))
            val first = if (transparent) 1 else 0
            while (boxes.size < PALETTE_SIZE - first) {
                if (!boxes.element().canSplit) break
                boxes.remove().split(boxes, offsets, temp)
            }

            val palette = ByteArray(PALETTE_SIZE * 3)
            var index = first
            for (box in boxes) box.assign(palette, lookup, index++)
            for (i in argb.indices) {
                val pixel = argb[i]
                if (transparent && pixel ushr 24 < 128) {
                    outIndices[i] = 0
                    continue
                }
                outIndices[i] = lookup[rgb555(pixel)]
            }
            return palette
        }
    }

    private class ColorBox(
        private val colors: IntArray,
        private val start: Int,
        private val end: Int,
        private val hist: IntArray,
    ) {
        private var minR = 31
        private var maxR = 0
        private var minG = 31
        private var maxG = 0
        private var minB = 31
        private var maxB = 0
        private var totalCount = 0

        init {
            for (i in start until end) {
                val c = colors[i]
                val r = (c ushr 10) and 0x1F
                val g = (c ushr 5) and 0x1F
                val b = c and 0x1F
                if (r < minR) minR = r
                if (r > maxR) maxR = r
                if (g < minG) minG = g
                if (g > maxG) maxG = g
                if (b < minB) minB = b
                if (b > maxB) maxB = b
                totalCount += hist[c]
            }
        }

        val canSplit: Boolean get() = end - start > 1

        val priority: Long
            get() {
                if (!canSplit) return 0L
                val range = maxOf(maxR - minR, maxG - minG, maxB - minB).coerceAtLeast(1)
                return range.toLong() * totalCount.toLong()
            }

        fun split(boxes: PriorityQueue<ColorBox>, offsets: IntArray, temp: IntArray) {
            val rRange = maxR - minR
            val gRange = maxG - minG
            val bRange = maxB - minB
            val shift = when {
                rRange >= gRange && rRange >= bRange -> 10
                gRange >= bRange -> 5
                else -> 0
            }
            // 同一帧内依次切分颜色盒，复用计数表和排序缓冲区并保留同色顺序。
            offsets.fill(0)
            for (i in start until end) offsets[(colors[i] ushr shift) and 0x1F]++
            var sum = 0
            for (k in offsets.indices) {
                val size = offsets[k]
                offsets[k] = sum
                sum += size
            }
            for (i in start until end) {
                val c = colors[i]
                val k = (c ushr shift) and 0x1F
                temp[offsets[k]++] = c
            }
            System.arraycopy(temp, 0, colors, start, end - start)

            val half = totalCount / 2
            var acc = 0
            var splitIdx = start + 1
            for (i in start until end - 1) {
                acc += hist[colors[i]]
                splitIdx = i + 1
                if (acc >= half) break
            }
            boxes.add(ColorBox(colors, start, splitIdx, hist))
            boxes.add(ColorBox(colors, splitIdx, end, hist))
        }

        fun assign(palette: ByteArray, lookup: ByteArray, index: Int) {
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            for (i in start until end) {
                val c = colors[i]
                val w = hist[c].toLong()
                val r5 = (c ushr 10) and 0x1F
                val g5 = (c ushr 5) and 0x1F
                val b5 = c and 0x1F
                sumR += ((r5 shl 3) or (r5 ushr 2)) * w
                sumG += ((g5 shl 3) or (g5 ushr 2)) * w
                sumB += ((b5 shl 3) or (b5 ushr 2)) * w
                lookup[c] = index.toByte()
            }
            val base = index * 3
            palette[base] = (sumR / totalCount).toByte()
            palette[base + 1] = (sumG / totalCount).toByte()
            palette[base + 2] = (sumB / totalCount).toByte()
        }
    }

    // 字典以 8 位颜色索引起步，码长达到 12 位后清表。
    private suspend fun writeLzwImageData(out: OutputStream, pixels: ByteArray, dictionary: IntArray) {
        val context = currentCoroutineContext()
        val minCodeSize = 8
        out.write(minCodeSize)

        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var nextCode = eofCode + 1

        dictionary.fill(0)
        val block = ByteArray(255)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        fun emitCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                block[blockLen++] = (bitBuf and 0xFF).toByte()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
                if (blockLen == 255) flushBlock()
            }
        }

        emitCode(clearCode)
        var prefix = pixels[0].toInt() and 0xFF
        for (i in 1 until pixels.size) {
            if (i and 0xffff == 0) context.ensureActive()
            val k = pixels[i].toInt() and 0xFF
            // 高 20 位存前缀和颜色，低 12 位存字典码。新增码从 258 起，零值可作为空槽。
            val key = (prefix shl 8) or k
            var slot = (key * 0x9e3779b9.toInt()) ushr (32 - HASH_BITS)
            while (dictionary[slot] != 0 && (dictionary[slot] ushr LZW_MAX_BITS) != key) {
                slot = (slot + 1) and dictionary.lastIndex
            }
            if (dictionary[slot] != 0) {
                prefix = dictionary[slot] and (LZW_MAX_TABLE_SIZE - 1)
                continue
            }
            emitCode(prefix)
            if (nextCode < LZW_MAX_TABLE_SIZE) {
                dictionary[slot] = (key shl LZW_MAX_BITS) or nextCode++
                if (nextCode > (1 shl codeSize)) codeSize++
            } else {
                emitCode(clearCode)
                dictionary.fill(0)
                codeSize = minCodeSize + 1
                nextCode = eofCode + 1
            }
            prefix = k
        }
        emitCode(prefix)
        emitCode(eofCode)
        if (bitCount > 0) {
            block[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushBlock()
        out.write(0)
    }
}
