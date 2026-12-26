package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.exportRange
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.list.isolateVerticalNestedScroll
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class NovelDownloadScope { SINGLE, SERIES, PARTIAL }

@Composable
private fun DownloadStatus.exportLabel(): String = when (this) {
    DownloadStatus.PENDING -> stringResource(Res.string.novel_msg_export_queued)
    DownloadStatus.DOWNLOADING -> stringResource(Res.string.downloads_queue_active)
    DownloadStatus.FAILED -> stringResource(Res.string.downloads_failed)
    DownloadStatus.DONE -> stringResource(Res.string.downloads_queue_done)
}

@Composable
fun NovelExports.summary(): String? {
    val (target, state) = headline ?: return null
    val range = when {
        target.type == "novel" -> Res.string.novel_download_scope_single
        target.scope.isEmpty() -> Res.string.novel_download_scope_series
        else -> Res.string.novel_download_scope_partial
    }
    return "${stringResource(range)} · ${target.format} · ${state.exportLabel()}"
}

data class PartialChapter(val id: Long, val title: String?, val words: String?)

/** 限高内部滚动，避免章节过多把导出格式挤出屏幕。 */
private val PARTIAL_LIST_MAX_HEIGHT = 280.dp
private const val PARTIAL_LIST_MAX_HEIGHT_FRACTION = 0.35f

fun partialChapterListMaxHeight(screenHeightDp: Int): Dp =
    minOf(PARTIAL_LIST_MAX_HEIGHT, (screenHeightDp.coerceAtLeast(0) * PARTIAL_LIST_MAX_HEIGHT_FRACTION).dp)

/**
 * 拦截 LazyColumn 触顶/触底后残余的纵向滚动与惯性，避免漏传给 ModalBottomSheet 的拖拽手势引发回弹抖动与重影；
 * 拖拽把手/标题/导出格式区域不受影响，仍可正常下拉关闭弹窗。
 */
fun createPartialListScrollConnection(): NestedScrollConnection = isolateVerticalNestedScroll()

private data class DownloadFormatInfo(
    val format: NovelExportFormat,
    val titleRes: UiStringId,
    val descRes: UiStringId,
    val icon: ImageVector,
    val accent: Color,
)

private val DOWNLOAD_FORMATS = listOf(
    DownloadFormatInfo(
        NovelExportFormat.TXT,
        Res.string.novel_download_txt_current,
        Res.string.novel_download_txt_current_desc,
        Icons.Filled.Description,
        SettingAccentBlue,
    ),
    DownloadFormatInfo(
        NovelExportFormat.EPUB,
        Res.string.novel_download_epub_current,
        Res.string.novel_download_epub_current_desc,
        Icons.AutoMirrored.Filled.MenuBook,
        SettingAccentTeal,
    ),
    DownloadFormatInfo(
        NovelExportFormat.PDF,
        Res.string.novel_download_pdf_current,
        Res.string.novel_download_pdf_current_desc,
        Icons.Filled.PictureAsPdf,
        SettingAccentOrange,
    ),
    DownloadFormatInfo(
        NovelExportFormat.MARKDOWN,
        Res.string.novel_download_markdown_current,
        Res.string.novel_download_markdown_current_desc,
        Icons.AutoMirrored.Filled.Notes,
        SettingAccentViolet,
    ),
    DownloadFormatInfo(
        NovelExportFormat.DOCX,
        Res.string.novel_download_docx_current,
        Res.string.novel_download_docx_current_desc,
        Icons.AutoMirrored.Filled.Article,
        SettingAccentGreen,
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> NovelDownloadLayout(
    isSeriesPage: Boolean,
    hasSeries: Boolean,
    loadDirectory: suspend () -> SeriesContents<T>,
    chapterId: (T) -> Long,
    chapterLabel: (T) -> PartialChapter,
    screenHeightDp: Int = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height.value.toInt(),
    onFormat: (NovelExportFormat, SeriesSelection<T>?) -> Unit,
    onDismiss: () -> Unit,
    exports: NovelExports = NovelExports(),
    partialScope: (List<T>) -> String = { "" },
) {
    ChapterPicker(
        isSeriesPage, hasSeries, loadDirectory, chapterId, chapterLabel, screenHeightDp,
    ) { selectable, selection, picker ->
        val range = remember(selection, exports.seriesId) { selection.exportRange(partialScope) }
        PixivBottomSheet(onDismissRequest = onDismiss) {
            // 外层 Column 不可挂 verticalScroll：同轴嵌套 LazyColumn 会与 ModalBottomSheet 拖拽手势冲突导致抖动重影
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = Spacing.lg),
            ) {
                PixivSheetHeader(
                    title = stringResource(Res.string.novel_download),
                    icon = Icons.Filled.Download,
                    accent = SettingAccentBlue,
                    modifier = Modifier.padding(horizontal = Spacing.lgPlus, vertical = Spacing.xs),
                )
                picker()
                // 与上方 LazyColumn 平级：竖屏无须滚动，矮屏/横屏下导出项独立可滚而不嵌套章节列表
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    DialogGroupTitle(stringResource(Res.string.novel_download_group_export))
                    DOWNLOAD_FORMATS.forEach { info ->
                        val status = if (selectable) exports.status(info.format.name, range) else null
                        DownloadOption(
                            icon = info.icon,
                            accent = info.accent,
                            title = stringResource(info.titleRes),
                            subtitle = when {
                                status == DownloadStatus.FAILED -> "${status.exportLabel()} · ${stringResource(Res.string.downloads_retry)}"
                                status != null -> status.exportLabel()
                                else -> stringResource(info.descRes)
                            },
                            enabled = selectable && status?.active != true,
                            onClick = { onFormat(info.format, selection) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun <T> ChapterPicker(
    isSeriesPage: Boolean,
    hasSeries: Boolean,
    loadDirectory: suspend () -> SeriesContents<T>,
    chapterId: (T) -> Long,
    chapterLabel: (T) -> PartialChapter,
    screenHeightDp: Int = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height.value.toInt(),
    initialChapter: Long? = null,
    summary: (@Composable (count: Int, total: Int, filtered: Boolean) -> Unit)? = null,
    content: @Composable (ready: Boolean, selection: SeriesSelection<T>?, picker: @Composable ColumnScope.() -> Unit) -> Unit,
) {
    // 默认值由页面类型决定，与分册数据加载状态无关
    val defaultScope = if (isSeriesPage) NovelDownloadScope.SERIES else NovelDownloadScope.SINGLE
    var scope by rememberSaveable { mutableStateOf(defaultScope) }
    var changedIds by rememberSaveable(initialChapter) { mutableStateOf(emptySet<Long>()) }
    val needsSeries = scope != NovelDownloadScope.SINGLE
    var directory by remember { mutableStateOf<SeriesContents<T>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(needsSeries, attempt) {
        if (!needsSeries || directory != null) return@LaunchedEffect
        failed = false
        try {
            val data = loadDirectory()
            ensureActive()
            directory = data
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ensureActive()
            failed = true
        }
    }
    val partialChapters = remember(directory, scope) {
        if (scope == NovelDownloadScope.PARTIAL) directory?.chapters.orEmpty().map(chapterLabel) else emptyList()
    }
    // 系列页默认全选；从当前章节发起离线下载时只预选当前章。变更只作用于本次仍可见的分册。
    val selectedIds = remember(partialChapters, initialChapter, changedIds) {
        partialChapters.mapNotNullTo(linkedSetOf()) { row ->
            val initial = initialChapter == null || row.id == initialChapter
            row.id.takeIf { initial != (it in changedIds) }
        }
    }
    val selection = remember(directory, selectedIds, scope) {
        if (!needsSeries) null else directory?.select(selectedIds.takeIf { scope == NovelDownloadScope.PARTIAL }, chapterId)
    }
    val partialListMaxHeight = partialChapterListMaxHeight(screenHeightDp)
    val partialListScrollConnection = remember { createPartialListScrollConnection() }
    content(!needsSeries || selection != null, selection) {
        if (isSeriesPage || hasSeries) {
            val seriesLabel = if (directory?.filtered == true) Res.string.novel_download_visible_chapters
                else Res.string.novel_download_scope_series
            val options = buildList {
                if (!isSeriesPage) add(NovelDownloadScope.SINGLE to Res.string.novel_download_scope_single)
                add(NovelDownloadScope.SERIES to seriesLabel)
                if (isSeriesPage || initialChapter != null) add(NovelDownloadScope.PARTIAL to Res.string.novel_download_scope_partial)
            }
            PillSegmentedRow(
                options = options,
                selected = scope,
                onSelect = { scope = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lgPlus, vertical = Spacing.xs),
            )
        }
        if (needsSeries && directory?.chapters.isNullOrEmpty()) {
            when {
                failed -> TextButton(
                    onClick = { attempt++ },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text(stringResource(Res.string.detail_load_retry)) }
                directory == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> Text(
                    text = stringResource(Res.string.novel_export_series_empty),
                    modifier = Modifier.padding(horizontal = Spacing.lgPlus, vertical = Spacing.xs),
                )
            }
        } else if (needsSeries && summary != null) {
            summary(selection?.chapters?.size ?: 0, directory?.chapters?.size ?: 0, directory?.filtered == true)
        }
        if (scope == NovelDownloadScope.PARTIAL && partialChapters.isNotEmpty()) {
            if (summary == null) Text(
                text = stringResource(
                    Res.string.novel_download_select_hint,
                    selectedIds.size,
                    partialChapters.size
                ),
                style = novelMetaStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.lgPlus, vertical = Spacing.xs),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = partialListMaxHeight)
                    .nestedScroll(partialListScrollConnection),
            ) {
                items(partialChapters, key = { it.id }) { novel ->
                    PartialChapterRow(
                        novel = novel,
                        checked = novel.id in selectedIds,
                        onCheckedChange = { checked ->
                            val initial = initialChapter == null || novel.id == initialChapter
                            changedIds = if (checked == initial) changedIds - novel.id else changedIds + novel.id
                        },
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun PartialChapterRow(
    novel: PartialChapter,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = Spacing.lgPlus, vertical = Spacing.xsPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(Sizes.s20),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.smPlus),
        ) {
            Text(
                text = novel.title.orEmpty(),
                style = novelOptionTitleStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (novel.words != null) {
                Text(
                    text = stringResource(
                        Res.string.novel_chapter_word,
                        novel.words
                    ),
                    style = novelSmallLabelStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun DialogGroupTitle(text: String) {
    Text(
        text = text,
        style = novelMetaStyle(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.md, bottom = Spacing.xxs, start = Spacing.lgPlus, end = Spacing.lgPlus),
    )
}

@Composable
private fun DownloadOption(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = Spacing.lgPlus, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentIconBadge(
            icon = icon,
            accent = accent,
            size = Sizes.s36,
            cornerRadius = 10.dp,
            iconSize = Sizes.s18,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.md),
        ) {
            Text(
                text = title,
                style = novelOptionTitleStyle(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = novelSmallLabelStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
        }
    }
}
