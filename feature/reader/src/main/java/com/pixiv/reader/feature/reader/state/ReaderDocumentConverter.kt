package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.convertScript

internal class ReaderDocumentConverter {
    private var source: NovelDocument? = null
    private val variants = mutableMapOf<Int, NovelDocument>()

    @Synchronized
    fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit = {}): NovelDocument {
        if (mode !in 1..2) return document
        if (source !== document) {
            variants.clear()
            source = document
        }
        return variants.getOrPut(mode) { document.convertScript(mode, checkActive) }
    }
}
