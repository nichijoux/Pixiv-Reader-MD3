package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.feature.novel.data.NovelExportFormat

/**
 * 范围标签与默认选中由此决定，与分册数据是否已加载解耦：Detail「单个文件 / 整个系列」（[hasSeries]
 * 控制是否显示切换），Series「整个系列 / 选取部分」，后者 partialChapters 异步到达不影响标签与默认值。
 */
sealed interface DownloadSheetConfig {
    data class Detail(val hasSeries: Boolean) : DownloadSheetConfig
    data class Series(val partialChapters: List<Novel>) : DownloadSheetConfig
}

@Composable
internal fun DownloadSheet(
    config: DownloadSheetConfig,
    onFormat: (NovelExportFormat, NovelDownloadScope, List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val chapters = (config as? DownloadSheetConfig.Series)?.partialChapters.orEmpty()
    NovelDownloadLayout(
        isSeriesPage = config is DownloadSheetConfig.Series,
        hasSeries = (config as? DownloadSheetConfig.Detail)?.hasSeries == true,
        partialChapters = remember(chapters) {
            chapters.map { novel ->
                PartialChapter(novel.id, novel.title, novel.text_length?.takeIf { it > 0 }?.let { formatCountForNovel(it) })
            }
        },
        screenHeightDp = LocalConfiguration.current.screenHeightDp,
        onFormat = onFormat,
        onDismiss = onDismiss,
    )
}

/** 详情全屏页 / 右栏 pane 共用：范围切换 + 导出格式列表，结果经 [onExport] 转发 VM。 */
@Composable
internal fun NovelDetailDownloadSheet(
    visible: Boolean,
    seriesId: Long?,
    onExport: (formatName: String, series: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    DownloadSheet(
        // 真实系列 id 必为正，过滤 pixiv 的 Series(id=0) 空对象误判
        config = DownloadSheetConfig.Detail(seriesId?.let { it > 0L } == true),
        onFormat = { format: NovelExportFormat, scope: NovelDownloadScope, _: List<Long> ->
            onExport(format.name, scope == NovelDownloadScope.SERIES)
        },
        onDismiss = onDismiss,
    )
}
