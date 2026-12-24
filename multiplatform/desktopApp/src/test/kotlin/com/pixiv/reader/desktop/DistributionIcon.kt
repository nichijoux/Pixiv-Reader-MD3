package com.pixiv.reader.desktop

import org.jetbrains.skia.EncodedImageFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

/** 桌面安装包与窗口共用 SVG 原稿，构建时再生成平台图标。 */
object DistributionIcon {
    @JvmStatic fun main(arguments: Array<String>) {
        val root = Files.createDirectories(Path.of(arguments.single()))
        Files.write(root.resolve("pixiv.png"), png(512))

        val images = desktopIconSizes.map(::png)
        var offset = 6 + 16 * images.size
        val ico = ByteBuffer.allocate(offset + images.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        ico.putShort(0).putShort(1).putShort(images.size.toShort())
        images.forEachIndexed { index, image ->
            // ICO 目录项的宽高各占一字节，256px 按规范记为 0。
            val size = desktopIconSizes[index].toByte()
            ico.put(size).put(size).putShort(0).putShort(1).putShort(32)
            ico.putInt(image.size).putInt(offset)
            offset += image.size
        }
        images.forEach { ico.put(it) }
        Files.write(root.resolve("pixiv.ico"), ico.array())
    }

    private fun png(size: Int): ByteArray = renderIcon(size).use { image ->
        requireNotNull(image.encodeToData(EncodedImageFormat.PNG, 100, 9)).use { it.bytes }
    }
}
