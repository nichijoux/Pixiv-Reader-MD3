package com.pixiv.reader.core.novel.util

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.IOException
import java.nio.ByteBuffer

// 仅替换显示文本。即使一个码点占用的 UTF-16 长度改变，全文、查找和段落范围仍指向原文。
fun NovelDocument.convertScript(mode: Int, checkActive: () -> Unit = {}): NovelDocument {
    if (mode !in 1..2) return this
    fun replace(text: String): String {
        checkActive()
        return if (mode == 1) ChineseScriptConverter.toTraditional(text) else ChineseScriptConverter.toSimplified(text)
    }
    val display = blocks.map { block ->
        when (block) {
            is NovelBlock.Paragraph -> replace(block.text).let { if (it == block.text) block else block.copy(text = it) }
            is NovelBlock.Heading -> replace(block.text).let { if (it == block.text) block else block.copy(text = it) }
            is NovelBlock.Quote -> replace(block.text).let { if (it == block.text) block else block.copy(text = it) }
            else -> block
        }
    }
    checkActive()
    return copy(blocks = display)
}

object ChineseScriptConverter {
    private val traditional by lazy { load("s2t") }
    private val simplified by lazy { load("t2s") }
    private val normalization by lazy { load("normalize") }

    private fun load(name: String): Dictionary? = try {
        javaClass.getResourceAsStream("/opencc/$name.bin")?.use { Dictionary(it.readBytes()) }
    } catch (_: IOException) {
        null
    }

    // 仅 CJK 兼容表意文字需要先做规范化，避免每段都额外遍历一遍词典。
    private fun normalize(text: String): String {
        if (text.none { it in '\uF900'..'\uFAFF' || it == '\uD87E' }) return text
        return normalization?.convert(text) ?: text
    }

    fun toTraditional(text: String): String = traditional?.convert(normalize(text)) ?: text

    fun toSimplified(text: String): String = simplified?.convert(normalize(text)) ?: text

    private class Dictionary(bytes: ByteArray) {
        private val labels: CharArray
        private val children: IntArray
        private val offsets: IntArray
        private val values: String
        private val first = IntArray(Char.MAX_VALUE.code + 1)

        // scripts/sync_opencc.py 按广度优先写入节点，同一父节点的子节点连续且有序。
        init {
            val data = ByteBuffer.wrap(bytes)
            require(data.int == 0x50524431) // PRD1
            val size = data.int
            labels = CharArray(size)
            children = IntArray(size + 1)
            offsets = IntArray(size + 1)
            children[0] = 1
            for (i in labels.indices) {
                labels[i] = data.char
                children[i + 1] = children[i] + data.char.code
                offsets[i + 1] = offsets[i] + (data.get().toInt() and 0xFF)
            }
            require(children.last() == size && offsets.last() * 2 == data.remaining())
            values = String(bytes, data.position(), data.remaining(), Charsets.UTF_16BE)
            for (i in 1 until children[1]) first[labels[i].code] = i
        }

        fun convert(text: String): String {
            var output: StringBuilder? = null
            var start = 0
            var index = 0
            while (index < text.length) {
                var node = first[text[index].code]
                var cursor = index + 1
                var match = 0
                var end = cursor
                while (node > 0) {
                    if (offsets[node + 1] > offsets[node]) {
                        match = node
                        end = cursor
                    }
                    if (cursor == text.length || children[node] == children[node + 1]) break
                    node = labels.binarySearch(text[cursor++], children[node], children[node + 1])
                }
                if (match == 0) {
                    index = if (text[index] in '\u2FF0'..'\u2FFF') descriptionEnd(text, index) else index + 1
                    continue
                }
                val from = offsets[match]
                val to = offsets[match + 1]
                // “皇后”等原样词条也要消耗整个词，不能让其中的单字再次参与转换。
                if (to - from != end - index || !text.regionMatches(index, values, from, to - from)) {
                    if (output == null) output = StringBuilder(text.length)
                    output.append(text, start, index).append(values, from, to)
                    start = end
                }
                index = end
            }
            return output?.append(text, start, text.length)?.toString() ?: text
        }

        // 表意文字描述序列表示一个字，保留其中部件。深度和长度上限沿用 OpenCC。
        private fun descriptionEnd(text: String, start: Int): Int {
            var cursor = start
            var count = 0
            fun consume(depth: Int): Boolean {
                if (depth == 0 || cursor >= text.length || ++count > 64) return false
                val code = text.codePointAt(cursor)
                cursor += Character.charCount(code)
                val operands = when (code) {
                    0x2FF2, 0x2FF3 -> 3
                    0x2FFE, 0x2FFF -> 1
                    in 0x2FF0..0x2FFD -> 2
                    else -> 0
                }
                repeat(operands) { if (!consume(depth - 1)) return false }
                return true
            }
            return if (consume(16)) cursor else start + 1
        }
    }
}
