package com.pixiv.reader.desktop

import java.io.DataOutputStream
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream

object CompressFonts {
    @JvmStatic fun main(args: Array<String>) {
        val digest = MessageDigest.getInstance("SHA-256")
        val options = LZMA2Options(6).apply { dictSize = 3 shl 20 }
        XZOutputStream(File(args[1]).outputStream().buffered(), options).use { output ->
            DigestInputStream(File(args[0]).inputStream(), digest).use { input ->
                // 随包字库分三块，减少并行解压所需的字典内存。保留一个标准 XZ 流供低内存设备顺序读取。
                val block = ByteArray(11 shl 20)
                while (true) {
                    val count = input.readNBytes(block, 0, block.size)
                    if (count == 0) break
                    output.write(block, 0, count)
                    output.endBlock()
                }
            }
        }
        DataOutputStream(File(args[1].removeSuffix(".xz") + ".digest").outputStream()).use {
            it.writeInt(File(args[0]).length().toInt())
            it.write(digest.digest())
        }
    }
}
