package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelDocument

// 转换由同一会话串行驱动。切换简繁只替换显示块，跳转和进度始终使用原文坐标。
class ReaderDocumentConverter(
    private val render: (NovelDocument, Int, () -> Unit) -> NovelDocument,
) {
    private var source: NovelDocument? = null
    private val variants = mutableMapOf<Int, NovelDocument>()

    fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit = {}): NovelDocument {
        if (mode !in 1..2) return document
        if (source !== document) {
            variants.clear()
            source = document
        }
        return variants.getOrPut(mode) { render(document, mode, checkActive) }
    }
}
