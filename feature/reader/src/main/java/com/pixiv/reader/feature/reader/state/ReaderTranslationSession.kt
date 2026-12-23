package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.effectiveTargetLang
import com.pixiv.reader.core.network.translate.translationHost
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.ReaderTranslationSegment
import com.pixiv.reader.feature.reader.data.readerTranslationSegments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

internal class ReaderTranslationSession(
    scope: CoroutineScope,
    settings: StateFlow<TranslationSettings>,
    currentDocument: () -> NovelDocument?,
    buildIndex: suspend (NovelDocument) -> List<ReaderTranslationSegment> = {
        withContext(Dispatchers.Default) { readerTranslationSegments(it) }
    },
    translate: suspend (String, TranslationSettings, String) -> String,
) : ReaderTranslationController(
    scope, settings, currentDocument,
    language = { it.effectiveTargetLang() },
    endpointHost = { it.translationHost() },
    buildIndex = buildIndex,
    translate = translate,
)
