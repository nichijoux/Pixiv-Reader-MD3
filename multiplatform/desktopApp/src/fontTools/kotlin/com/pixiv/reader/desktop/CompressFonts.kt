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
        XZOutputStream(File(args[1]).outputStream().buffered(), LZMA2Options(6)).use { output ->
            DigestInputStream(File(args[0]).inputStream(), digest).use { it.copyTo(output) }
        }
        DataOutputStream(File(args[1].removeSuffix(".xz") + ".digest").outputStream()).use {
            it.writeInt(File(args[0]).length().toInt())
            it.write(digest.digest())
        }
    }
}
