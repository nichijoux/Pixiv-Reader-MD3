package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalConfiguration
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelDirectory
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.feature.novel.data.NovelExportFormat

@Composable
internal fun DownloadSheet(
    directory: NovelDirectory,
    exports: NovelExports,
    isSeriesPage: Boolean,
    hasSeries: Boolean,
    onFormat: (NovelExportFormat, SeriesSelection<Novel>?) -> Unit,
    onDismiss: () -> Unit,
) {
    val rules by directory.rules.collectAsStateWithLifecycle()
    key(directory, rules) {
        NovelDownloadLayout(
            isSeriesPage = isSeriesPage,
            hasSeries = hasSeries,
            loadDirectory = directory::load,
            chapterId = Novel::id,
            chapterLabel = { novel ->
                PartialChapter(novel.id, novel.title, novel.text_length?.takeIf { it > 0 }?.let { formatCountForNovel(it) })
            },
            screenHeightDp = LocalConfiguration.current.screenHeightDp,
            exports = exports,
            partialScope = { chapters -> novelScopeKey(exports.seriesId, chapters.map(Novel::id)) },
            onFormat = onFormat,
            onDismiss = onDismiss,
        )
    }
}

/** 详情全屏页 / 右栏 pane 共用：范围切换 + 导出格式列表，结果经 [onExport] 转发 VM。 */
@Composable
internal fun NovelDetailDownloadSheet(
    visible: Boolean,
    exports: NovelExports,
    directory: NovelDirectory,
    onExport: (formatName: String, selected: SeriesSelection<Novel>?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    DownloadSheet(
        directory = directory,
        isSeriesPage = false,
        exports = exports,
        hasSeries = (exports.seriesId ?: 0) > 0,
        onFormat = { format, selected -> onExport(format.name, selected) },
        onDismiss = onDismiss,
    )
}
