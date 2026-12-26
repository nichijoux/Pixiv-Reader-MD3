package com.pixiv.reader.core.common.media

import android.graphics.Bitmap
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
            val pixels = GifPixels(targetW, targetH)
            GifWriter.write(tmp, delaysMs, onProgress) { index ->
                val raw = frameAt(index) ?: error("Frame $index decode returned null")
                try {
                    val image = if (raw.width != targetW || raw.height != targetH) {
                        Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                    } else raw
                    try {
                        image.getPixels(pixels.argb, 0, targetW, 0, 0, targetW, targetH)
                    } finally {
                        if (image !== raw) image.recycle()
                    }
                } finally {
                    raw.recycle()
                }
                pixels
            }
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

    private fun fitDimensions(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (maxEdge <= 0 || longest <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / longest.toDouble()
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }

    private companion object {
        const val DEFAULT_MAX_EDGE = 720
    }
}
