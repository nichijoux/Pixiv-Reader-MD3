package com.pixiv.reader.feature.novel.ui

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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

// ── 下载底部弹窗 ─────────────────────────────────────────────────────────────

enum class NovelDownloadScope { SINGLE, SERIES, PARTIAL }

/**
 * 范围标签与默认选中由此决定，与分册数据是否已加载解耦：Detail「单个文件 / 整个系列」（[hasSeries]
 * 控制是否显示切换），Series「整个系列 / 选取部分」，后者 partialChapters 异步到达不影响标签与默认值。
 */
sealed interface DownloadSheetConfig {
    data class Detail(val hasSeries: Boolean) : DownloadSheetConfig
    data class Series(val partialChapters: List<Novel>) : DownloadSheetConfig
}

/** 限高内部滚动，避免章节过多把导出格式挤出屏幕。 */
private val PARTIAL_LIST_MAX_HEIGHT = 280.dp
private const val PARTIAL_LIST_MAX_HEIGHT_FRACTION = 0.35f

internal fun partialChapterListMaxHeight(screenHeightDp: Int): Dp =
    minOf(PARTIAL_LIST_MAX_HEIGHT, (screenHeightDp.coerceAtLeast(0) * PARTIAL_LIST_MAX_HEIGHT_FRACTION).dp)

/**
 * 拦截 LazyColumn 触顶/触底后残余的纵向滚动与惯性，避免漏传给 ModalBottomSheet 的拖拽手势引发回弹抖动与重影；
 * 拖拽把手/标题/导出格式区域不受影响，仍可正常下拉关闭弹窗。
 */
internal fun createPartialListScrollConnection(): NestedScrollConnection =
    object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset = available.copy(x = 0f)

        override suspend fun onPostFling(
            consumed: Velocity,
            available: Velocity,
        ): Velocity = available.copy(x = 0f)
    }

private data class DownloadFormatInfo(
    val format: NovelExportFormat,
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
    val accent: Color,
)

private val DOWNLOAD_FORMATS = listOf(
    DownloadFormatInfo(
        NovelExportFormat.TXT,
        R.string.novel_download_txt_current,
        R.string.novel_download_txt_current_desc,
        Icons.Filled.Description,
        SettingAccentBlue,
    ),
    DownloadFormatInfo(
        NovelExportFormat.EPUB,
        R.string.novel_download_epub_current,
        R.string.novel_download_epub_current_desc,
        Icons.AutoMirrored.Filled.MenuBook,
        SettingAccentTeal,
    ),
    DownloadFormatInfo(
        NovelExportFormat.PDF,
        R.string.novel_download_pdf_current,
        R.string.novel_download_pdf_current_desc,
        Icons.Filled.PictureAsPdf,
        SettingAccentOrange,
    ),
    DownloadFormatInfo(
        NovelExportFormat.MARKDOWN,
        R.string.novel_download_markdown_current,
        R.string.novel_download_markdown_current_desc,
        Icons.AutoMirrored.Filled.Notes,
        SettingAccentViolet,
    ),
    DownloadFormatInfo(
        NovelExportFormat.DOCX,
        R.string.novel_download_docx_current,
        R.string.novel_download_docx_current_desc,
        Icons.AutoMirrored.Filled.Article,
        SettingAccentGreen,
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadSheet(
    config: DownloadSheetConfig,
    onFormat: (NovelExportFormat, NovelDownloadScope, List<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    val isSeriesPage = config is DownloadSheetConfig.Series
    val partialChapters = (config as? DownloadSheetConfig.Series)?.partialChapters.orEmpty()
    // 默认值由页面类型决定，与分册数据加载状态无关
    val defaultScope = if (isSeriesPage) NovelDownloadScope.SERIES else NovelDownloadScope.SINGLE
    var scope by rememberSaveable { mutableStateOf(defaultScope) }
    var selectedIds by rememberSaveable(partialChapters) {
        mutableStateOf(partialChapters.map { it.id }.toSet())
    }
    val partialListMaxHeight = partialChapterListMaxHeight(LocalConfiguration.current.screenHeightDp)
    val partialListScrollConnection = remember { createPartialListScrollConnection() }
    PixivBottomSheet(onDismissRequest = onDismiss) {
        // 外层 Column 不可挂 verticalScroll：同轴嵌套 LazyColumn 会与 ModalBottomSheet 拖拽手势冲突导致抖动重影
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.lg),
        ) {
            PixivSheetHeader(
                title = stringResource(R.string.novel_download_title),
                icon = Icons.Filled.Download,
                accent = SettingAccentBlue,
                modifier = Modifier.padding(horizontal = Spacing.lgPlus, vertical = Spacing.xs),
            )
            if (isSeriesPage || (config as? DownloadSheetConfig.Detail)?.hasSeries == true) {
                // 系列页「整个系列 / 选取部分」；详情页「单个文件 / 整个系列」
                val options = if (isSeriesPage) {
                    listOf(
                        NovelDownloadScope.SERIES to R.string.novel_download_scope_series,
                        NovelDownloadScope.PARTIAL to R.string.novel_download_scope_partial,
                    )
                } else {
                    listOf(
                        NovelDownloadScope.SINGLE to R.string.novel_download_scope_single,
                        NovelDownloadScope.SERIES to R.string.novel_download_scope_series,
                    )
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
            if (isSeriesPage && scope == NovelDownloadScope.PARTIAL) {
                Text(
                    text = stringResource(
                        R.string.novel_download_select_hint,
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
                                selectedIds =
                                    if (checked) selectedIds + novel.id else selectedIds - novel.id
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            // 与上方 LazyColumn 平级：竖屏无须滚动，矮屏/横屏下导出项独立可滚而不嵌套章节列表
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                DialogGroupTitle(stringResource(R.string.novel_download_group_export))
                DOWNLOAD_FORMATS.forEach { info ->
                    DownloadOption(
                        icon = info.icon,
                        accent = info.accent,
                        title = stringResource(info.titleRes),
                        subtitle = stringResource(info.descRes),
                        // 未选中任何分册时禁用
                        enabled = !(scope == NovelDownloadScope.PARTIAL && selectedIds.isEmpty()),
                        onClick = {
                            when (scope) {
                                NovelDownloadScope.SINGLE -> onFormat(
                                    info.format,
                                    NovelDownloadScope.SINGLE,
                                    emptyList()
                                )

                                NovelDownloadScope.SERIES -> onFormat(
                                    info.format,
                                    NovelDownloadScope.SERIES,
                                    emptyList()
                                )

                                NovelDownloadScope.PARTIAL -> onFormat(
                                    info.format,
                                    NovelDownloadScope.PARTIAL,
                                    selectedIds.toList()
                                )
                            }
                        },
                    )
                }
            }
        }
    }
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

@Composable
private fun PartialChapterRow(
    novel: Novel,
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
            if ((novel.text_length ?: 0) > 0) {
                Text(
                    text = stringResource(
                        R.string.novel_chapter_word,
                        formatCountForNovel(novel.text_length ?: 0)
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
