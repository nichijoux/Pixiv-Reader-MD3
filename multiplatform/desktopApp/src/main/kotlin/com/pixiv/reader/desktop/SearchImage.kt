package com.pixiv.reader.desktop

import com.pixiv.reader.shared.SearchImage
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.max

/** 限制输入与解码尺寸，重新绘制首帧，上传时不包含源文件的 EXIF 和本地文件名。 */
internal fun prepareSearchImage(file: File): SearchImage {
    require(file.isFile && file.length() in 1L..(40L shl 20))
    val decoded = requireNotNull(ImageIO.createImageInputStream(file)).use { input ->
        val reader = ImageIO.getImageReaders(input).next()
        try {
            reader.setInput(input, true, true)
            val w = reader.getWidth(0)
            val h = reader.getHeight(0)
            require(w > 0 && h > 0 && w.toLong() * h <= 100_000_000L)
            val sample = ceil(max(w, h) / 2048.0).toInt()
            reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(sample, sample, 0, 0) })
        } finally {
            reader.dispose()
        }
    }
    val ratio = (1024.0 / max(decoded.width, decoded.height)).coerceAtMost(1.0)
    val clean = BufferedImage((decoded.width * ratio).toInt().coerceAtLeast(1),
        (decoded.height * ratio).toInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB)
    val canvas = clean.createGraphics()
    try {
        canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        canvas.drawImage(decoded, 0, 0, clean.width, clean.height, Color.WHITE, null)
    } finally {
        canvas.dispose()
        decoded.flush()
    }
    val output = ByteArrayOutputStream()
    check(ImageIO.write(clean, "jpg", output))
    return SearchImage(file.name, output.toByteArray())
}
