package com.pixiv.reader.desktop

import java.io.File
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream

object CompressFonts {
    @JvmStatic fun main(args: Array<String>) {
        XZOutputStream(File(args[1]).outputStream().buffered(), LZMA2Options(6)).use { output ->
            File(args[0]).inputStream().use { it.copyTo(output) }
        }
    }
}
