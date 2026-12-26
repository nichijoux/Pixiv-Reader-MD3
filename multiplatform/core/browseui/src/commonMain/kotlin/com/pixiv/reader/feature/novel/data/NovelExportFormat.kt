package com.pixiv.reader.feature.novel.data

enum class NovelExportFormat {
    TXT, EPUB, PDF, MARKDOWN, DOCX;

    val extension get() = if (this == MARKDOWN) "md" else name.lowercase()
}
