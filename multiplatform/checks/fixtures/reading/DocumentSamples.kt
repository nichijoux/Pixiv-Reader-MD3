package com.pixiv.reader.testing

internal object DocumentSamples {
    const val text = "中文 编码示例𠀀"
    const val line = "头发𬘓"
    const val converted = "頭髮紃"
    val chapters = List(160) { line }.joinToString("\n")
    val utf8 = text.encodeToByteArray()
    val bom = "\uFEFF$text".encodeToByteArray()

    // 固定双字节和四字节原文，避免用被测运行时的编码器生成预期输入。
    val gb18030 = "d6d0cec420b1e0c2ebcabec0fd95328236".hexToByteArray()
    val truncated = byteArrayOf(0x41, 0x81.toByte())
}
