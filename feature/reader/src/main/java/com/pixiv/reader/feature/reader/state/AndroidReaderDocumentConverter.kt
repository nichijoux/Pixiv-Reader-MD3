package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.util.convertScript

internal fun androidReaderDocumentConverter() = ReaderDocumentConverter { document, mode, checkActive ->
    document.convertScript(mode, checkActive)
}
