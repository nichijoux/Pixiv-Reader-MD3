package com.pixiv.reader.desktop

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

/** 将现有启动图标作为原尺寸 PNG 写入 ICO，避免维护多份二进制图标。 */
object DistributionIcon {
    @JvmStatic fun main(arguments: Array<String>) {
        val root = Files.createDirectories(Path.of(arguments.single()))
        val png = renderIcon(256).use { icon -> requireNotNull(icon.encodeToData()).use { it.bytes } }
        Files.write(root.resolve("pixiv.png"), png)
        val ico = ByteBuffer.allocate(22 + png.size).order(ByteOrder.LITTLE_ENDIAN)
        ico.putShort(0).putShort(1).putShort(1)
        ico.putInt(0).putShort(1).putShort(32)
        ico.putInt(png.size).putInt(22).put(png)
        Files.write(root.resolve("pixiv.ico"), ico.array())
    }
}
