package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.imageDimensions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jcodec.api.awt.AWTSequenceEncoder
import org.jcodec.common.io.NIOUtils
import org.jcodec.common.model.Rational
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode
import kotlin.math.roundToInt

private fun AnimationArchive.image(index: Int): BufferedImage {
    val bytes = bytes(index)
    val (width, height) = requireNotNull(imageDimensions(bytes))
    require(width > 0 && height > 0 && width.toLong() * height <= 20_000_000L)
    return requireNotNull(ImageIO.read(bytes.inputStream()))
}

internal suspend fun AnimationArchive.writeGif(file: Path) {
    val writer = ImageIO.getImageWritersByFormatName("gif").next()
    val context = currentCoroutineContext()
    try {
        ImageIO.createImageOutputStream(file.toFile()).use { out ->
            writer.output = out
            writer.prepareWriteSequence(null)
            repeat(count) { index ->
                context.ensureActive()
                val frame = image(index)
                val params = writer.defaultWriteParam
                val meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(frame), params)
                val name = meta.nativeMetadataFormatName
                val root = meta.getAsTree(name) as IIOMetadataNode
                val control = root.getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode
                control.setAttribute("delayTime", (duration(index) / 10f).roundToInt().coerceAtLeast(1).toString())
                control.setAttribute("disposalMethod", "none")
                if (index == 0) {
                    val apps = IIOMetadataNode("ApplicationExtensions")
                    val ext = IIOMetadataNode("ApplicationExtension")
                    ext.setAttribute("applicationID", "NETSCAPE")
                    ext.setAttribute("authenticationCode", "2.0")
                    ext.userObject = byteArrayOf(1, 0, 0)
                    apps.appendChild(ext)
                    root.appendChild(apps)
                }
                meta.setFromTree(name, root)
                writer.writeToSequence(IIOImage(frame, null, meta), params)
            }
            writer.endWriteSequence()
        }
    } finally {
        writer.dispose()
    }
}

/** 累计时长映射到 30fps 时间轴，避免每帧独立取整导致长动画漂移。 */
internal suspend fun AnimationArchive.writeMp4(file: Path) {
    val context = currentCoroutineContext()
    NIOUtils.writableChannel(file.toFile()).use { channel ->
        val encoder = AWTSequenceEncoder(channel, Rational.R(30, 1))
        var elapsed = 0L
        var written = 0
        var surface: BufferedImage? = null
        repeat(count) { index ->
            context.ensureActive()
            val frame = image(index)
            val canvas = surface ?: BufferedImage((frame.width + 1) and -2, (frame.height + 1) and -2,
                BufferedImage.TYPE_3BYTE_BGR).also { surface = it }
            val painter = canvas.createGraphics()
            try {
                painter.clearRect(0, 0, canvas.width, canvas.height)
                painter.drawImage(frame, 0, 0, null)
            } finally {
                painter.dispose()
            }
            elapsed += duration(index)
            val target = ((elapsed * 30 + 500) / 1000).toInt().coerceAtLeast(1)
            while (written < target) {
                context.ensureActive()
                encoder.encodeImage(canvas)
                written++
            }
        }
        encoder.finish()
    }
}
