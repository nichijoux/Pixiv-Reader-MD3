package com.pixiv.reader.core.common.media

import android.graphics.Bitmap
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.PriorityQueue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 编码及容器收尾都可能失败。新文件确认完整之前，旧文件仍可供阅读和相册回执校验。
internal suspend fun encodeAnimationFile(out: File, write: suspend (File) -> Unit): File {
    val staged = File(out.parentFile, "${out.name}.tmp")
    try {
        currentCoroutineContext().ensureActive()
        write(staged)
        currentCoroutineContext().ensureActive()
        check(staged.isFile && staged.length() > 0L)
        Files.move(staged.toPath(), out.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        return out
    } finally {
        staged.delete()
    }
}

/**
 * 轻量纯 Kotlin GIF89a 动图编码器：每帧使用 Median-Cut 256 色自适应局部调色板 + RGB555 O(1) 映射 + 标准 LZW 压缩，
 * 避免引入重型原生编码库，同时把超大图等比钳制在安全长边以内防止 OOM。
 */
class GifFrameEncoder {

    suspend fun encode(
        width: Int,
        height: Int,
        delaysMs: IntArray,
        frameAt: (Int) -> Bitmap?,
        out: File,
        maxEdge: Int = DEFAULT_MAX_EDGE,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<File> = runCatching {
        require(width > 0 && height > 0) { "Invalid dimensions: ${width}x$height" }
        require(delaysMs.isNotEmpty()) { "No frames to encode" }

        val (targetW, targetH) = fitDimensions(width, height, maxEdge)
        encodeAnimationFile(out) { tmp ->
            BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).use { stream ->
                val pixels = IntArray(targetW * targetH)
                encodePixels(
                    width = targetW,
                    height = targetH,
                    delaysMs = delaysMs,
                    frameAt = { index ->
                        val raw = frameAt(index) ?: error("Frame $index decode returned null")
                        val scaled = if (raw.width != targetW || raw.height != targetH) {
                            Bitmap.createScaledBitmap(raw, targetW, targetH, true).also {
                                if (it !== raw) raw.recycle()
                            }
                        } else {
                            raw
                        }
                        try {
                            scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                        } finally {
                            scaled.recycle()
                        }
                        pixels
                    },
                    out = stream,
                    onProgress = onProgress,
                )
            }
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

    internal suspend fun encodePixels(
        width: Int,
        height: Int,
        delaysMs: IntArray,
        frameAt: (Int) -> IntArray,
        out: OutputStream,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        writeHeader(out, width, height)
        writeNetscapeLoopExtension(out)
        val timeline = FrameTimeline(delaysMs)
        val total = delaysMs.size
        val indices = ByteArray(width * height)
        for (i in 0 until total) {
            currentCoroutineContext().ensureActive()
            val argb = frameAt(i)
            val quantized = quantizeMedianCut(argb, indices)
            val delayCs = timeline.gifCentiseconds(i)
            writeGraphicControlExtension(out, delayCs)
            writeImageDescriptor(out, width, height)
            out.write(quantized)
            writeLzwImageData(out, indices)
            onProgress(i + 1, total)
        }
        out.write(0x3B)
        out.flush()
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

    private fun writeGraphicControlExtension(out: OutputStream, delayCs: Int) {
        out.write(0x21)
        out.write(0xF9)
        out.write(4)
        // disposal = 1 (do not dispose), no user input, no transparency
        out.write(0x04)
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
        // local color table flag = 1, size = 7 (2^(7+1) = 256 entries)
        out.write(0x87)
    }

    private fun writeLe16(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    /**
     * 在 RGB555 空间做直方图 + Median-Cut 量化出 256 色调色板，并将每个像素直接查表映射到 [outIndices]。
     */
    private fun quantizeMedianCut(argb: IntArray, outIndices: ByteArray): ByteArray {
        val hist = IntArray(RGB555_SIZE)
        for (pixel in argb) {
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
        while (boxes.size < PALETTE_SIZE) {
            val top = boxes.peek() ?: break
            if (!top.canSplit) break
            boxes.poll()
            val (left, right) = top.split()
            boxes.add(left)
            boxes.add(right)
        }

        val palette = ByteArray(PALETTE_SIZE * 3)
        val lookup = ByteArray(RGB555_SIZE)
        var paletteIdx = 0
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

    /** 标准 GIF 8-bit 起始 LZW 编码器（最大 12-bit，4096 项哈希表）。 */
    private fun writeLzwImageData(out: OutputStream, pixels: ByteArray) {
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

    private fun fitDimensions(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (maxEdge <= 0 || longest <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / longest.toDouble()
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }

    private companion object {
        const val DEFAULT_MAX_EDGE = 720
        const val PALETTE_SIZE = 256
        const val RGB555_SIZE = 32 * 32 * 32
        const val LZW_MAX_BITS = 12
        const val LZW_MAX_TABLE_SIZE = 1 shl LZW_MAX_BITS
        const val LZW_HASH_SIZE = 5003
    }
}
