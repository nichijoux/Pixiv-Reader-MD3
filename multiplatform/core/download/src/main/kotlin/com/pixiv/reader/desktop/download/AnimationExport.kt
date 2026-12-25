package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
import com.pixiv.reader.core.common.media.FrameTimeline
import com.pixiv.reader.core.novel.export.imageDimensions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jcodec.api.transcode.PixelStore
import org.jcodec.api.transcode.SinkImpl
import org.jcodec.api.transcode.VideoFrameWithPacket
import org.jcodec.common.Codec
import org.jcodec.common.Format
import org.jcodec.common.io.NIOUtils
import org.jcodec.common.model.Packet
import org.jcodec.scale.AWTUtil
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode

private fun AnimationArchive.image(index: Int): BufferedImage {
    val bytes = bytes(index)
    val (width, height) = requireNotNull(imageDimensions(bytes))
    require(width > 0 && height > 0 && width.toLong() * height <= ANIMATION_FRAME_PIXELS)
    return requireNotNull(ImageIO.read(bytes.inputStream()))
}

internal suspend fun AnimationArchive.writeGif(file: Path, progress: (Int, Int) -> Unit = { _, _ -> }) {
    val timeline = FrameTimeline(IntArray(count, ::duration))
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
                control.setAttribute("delayTime", timeline.gifCentiseconds(index).toString())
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
                progress(index + 1, count)
                context.ensureActive()
            }
            writer.endWriteSequence()
        }
    } finally {
        writer.dispose()
    }
}

// 仍由 JCodec 编码 H.264。直接传入逐帧时间戳，短于 1/30 秒的帧也不会被跳过。
internal suspend fun AnimationArchive.writeMp4(file: Path, progress: (Int, Int) -> Unit = { _, _ -> }) {
    val timeline = FrameTimeline(IntArray(count, ::duration))
    val context = currentCoroutineContext()
    NIOUtils.writableChannel(file.toFile()).use { channel ->
        val encoder = SinkImpl.createWithStream(channel, Format.MOV, Codec.H264, null)
        encoder.init()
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
            val packet = Packet.createPacket(
                null, timeline.startsUs[index] / 1000L, 1000, timeline.lengthUs(index) / 1000L,
                index.toLong(), Packet.FrameType.KEY, null,
            )
            val picture = AWTUtil.fromBufferedImage(canvas, encoder.inputColor)
            context.ensureActive()
            encoder.outputVideoFrame(VideoFrameWithPacket(packet, PixelStore.LoanerPicture(picture, 1)))
            progress(index + 1, count)
            context.ensureActive()
        }
        encoder.finish()
    }
}
