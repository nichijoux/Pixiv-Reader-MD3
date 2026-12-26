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
    private const val LZW_HASH_SIZE = 5003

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
            val palette = exactPalette(argb, indices, transparent) ?: quantizeMedianCut(argb, indices, transparent)
            context.ensureActive()
            writeGraphicControlExtension(out, timeline.gifCentiseconds(i), transparent)
            writeImageDescriptor(out, frame.width, frame.height)
            out.write(palette)
            writeLzwImageData(out, indices)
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

    /**
     * 在 RGB555 空间做直方图 + Median-Cut 量化出 256 色调色板，并将每个像素直接查表映射到 [outIndices]。
     */
    private fun quantizeMedianCut(argb: IntArray, outIndices: ByteArray, transparent: Boolean): ByteArray {
        val hist = IntArray(RGB555_SIZE)
        for (pixel in argb) {
            if (transparent && pixel ushr 24 < 128) continue
            val r5 = (pixel ushr 19) and 0x1F
            val g5 = (pixel ushr 11) and 0x1F
            val b5 = (pixel ushr 3) and 0x1F
            hist[(r5 shl 10) or (g5 shl 5) or b5]++
        }
        var uniqueCount = 0
        for (c in hist) if (c > 0) uniqueCount++
        val colors = IntArray(uniqueCount)
        var cursor = 0
        for (code in hist.indices) {
            if (hist[code] > 0) colors[cursor++] = code
        }

        val boxes = PriorityQueue<ColorBox>(compareByDescending { it.priority })
        if (uniqueCount > 0) {
            boxes.add(ColorBox(colors, 0, uniqueCount, hist))
        }
        val first = if (transparent) 1 else 0
        while (boxes.size < PALETTE_SIZE - first) {
            val top = boxes.peek() ?: break
            if (!top.canSplit) break
            boxes.poll()
            val (left, right) = top.split()
            boxes.add(left)
            boxes.add(right)
        }

        val palette = ByteArray(PALETTE_SIZE * 3)
        val lookup = ByteArray(RGB555_SIZE)
        var paletteIdx = first
        for (box in boxes) {
            val (r, g, b) = box.averageRgb()
            val base = paletteIdx * 3
            palette[base] = r.toByte()
            palette[base + 1] = g.toByte()
            palette[base + 2] = b.toByte()
            for (i in box.start until box.end) {
                lookup[colors[i]] = paletteIdx.toByte()
            }
            paletteIdx++
            if (paletteIdx >= PALETTE_SIZE) break
        }
        for (i in argb.indices) {
            val pixel = argb[i]
            if (transparent && pixel ushr 24 < 128) {
                outIndices[i] = 0
                continue
            }
            val r5 = (pixel ushr 19) and 0x1F
            val g5 = (pixel ushr 11) and 0x1F
            val b5 = (pixel ushr 3) and 0x1F
            outIndices[i] = lookup[(r5 shl 10) or (g5 shl 5) or b5]
        }
        return palette
    }

    private class ColorBox(
        private val colors: IntArray,
        val start: Int,
        val end: Int,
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

        fun split(): Pair<ColorBox, ColorBox> {
            val rRange = maxR - minR
            val gRange = maxG - minG
            val bRange = maxB - minB
            val shift = when {
                rRange >= gRange && rRange >= bRange -> 10
                gRange >= bRange -> 5
                else -> 0
            }
            // 按主通道 0..31 桶计数排序，O(n) 完成切分避免对象装箱
            val buckets = IntArray(32)
            for (i in start until end) {
                buckets[(colors[i] ushr shift) and 0x1F]++
            }
            val offsets = IntArray(32)
            var sum = 0
            for (k in 0 until 32) {
                offsets[k] = sum
                sum += buckets[k]
            }
            val temp = IntArray(end - start)
            for (i in start until end) {
                val c = colors[i]
                val k = (c ushr shift) and 0x1F
                temp[offsets[k]++] = c
            }
            System.arraycopy(temp, 0, colors, start, temp.size)

            val half = totalCount / 2
            var acc = 0
            var splitIdx = start + 1
            for (i in start until end - 1) {
                acc += hist[colors[i]]
                splitIdx = i + 1
                if (acc >= half) break
            }
            return ColorBox(colors, start, splitIdx, hist) to ColorBox(colors, splitIdx, end, hist)
        }

        fun averageRgb(): Triple<Int, Int, Int> {
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0L
            for (i in start until end) {
                val c = colors[i]
                val w = hist[c].toLong()
                val r5 = (c ushr 10) and 0x1F
                val g5 = (c ushr 5) and 0x1F
                val b5 = c and 0x1F
                sumR += ((r5 shl 3) or (r5 ushr 2)) * w
                sumG += ((g5 shl 3) or (g5 ushr 2)) * w
                sumB += ((b5 shl 3) or (b5 ushr 2)) * w
                count += w
            }
            if (count <= 0L) return Triple(0, 0, 0)
            return Triple(
                (sumR / count).toInt().coerceIn(0, 255),
                (sumG / count).toInt().coerceIn(0, 255),
                (sumB / count).toInt().coerceIn(0, 255),
            )
        }
    }

    // 字典以 8 位颜色索引起步，码长达到 12 位后清表。
    private suspend fun writeLzwImageData(out: OutputStream, pixels: ByteArray) {
        val context = currentCoroutineContext()
        val minCodeSize = 8
        out.write(minCodeSize)

        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        var codeSize = minCodeSize + 1
        var maxCode = (1 shl codeSize) - 1
        var nextCode = eofCode + 1

        val hashKeys = IntArray(LZW_HASH_SIZE) { -1 }
        val hashCodes = IntArray(LZW_HASH_SIZE)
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

        fun resetTable() {
            hashKeys.fill(-1)
            codeSize = minCodeSize + 1
            maxCode = (1 shl codeSize) - 1
            nextCode = eofCode + 1
        }

        emitCode(clearCode)
        if (pixels.isNotEmpty()) {
            var prefix = pixels[0].toInt() and 0xFF
            for (i in 1 until pixels.size) {
                if (i and 0xffff == 0) context.ensureActive()
                val k = pixels[i].toInt() and 0xFF
                val key = (prefix shl 8) or k
                var slot = ((prefix shl 4) xor k) % LZW_HASH_SIZE
                if (slot < 0) slot += LZW_HASH_SIZE
                var found = -1
                while (hashKeys[slot] != -1) {
                    if (hashKeys[slot] == key) {
                        found = hashCodes[slot]
                        break
                    }
                    slot++
                    if (slot == LZW_HASH_SIZE) slot = 0
                }
                if (found != -1) {
                    prefix = found
                } else {
                    emitCode(prefix)
                    if (nextCode < LZW_MAX_TABLE_SIZE) {
                        hashKeys[slot] = key
                        hashCodes[slot] = nextCode++
                        if (nextCode - 1 > maxCode && codeSize < LZW_MAX_BITS) {
                            codeSize++
                            maxCode = (1 shl codeSize) - 1
                        }
                    } else {
                        emitCode(clearCode)
                        resetTable()
                    }
                    prefix = k
                }
            }
            emitCode(prefix)
        }
        emitCode(eofCode)
        if (bitCount > 0) {
            block[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushBlock()
        out.write(0)
    }
}
