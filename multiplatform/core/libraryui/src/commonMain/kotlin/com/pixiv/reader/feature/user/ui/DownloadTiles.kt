package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.download.DownloadRow
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
internal fun <T> IllustDownloadGrid(
    entries: List<T>,
    key: (T) -> Any,
    row: (T) -> DownloadRow,
    progress: @Composable (T) -> Int,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onRetry: (T) -> Unit,
    onDelete: (T) -> Unit,
    content: @Composable (T, DownloadBadge) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyBox(stringResource(Res.string.downloads_empty_illust))
        return
    }
    val motionScheme = MaterialTheme.motionScheme
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(140.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.md,
            end = Spacing.md,
            top = Spacing.sm,
            bottom = Spacing.xl + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = 8.dp,
    ) {
        items(entries, key = key) { entry ->
            val item = row(entry)
            Column(modifier = animateFeedItem(Modifier, motionScheme)) {
                Box {
                    val badge = when (item.status) {
                        DownloadStatus.DOWNLOADING -> DownloadBadge.Running(progress(entry).coerceIn(0, 100) / 100f)
                        DownloadStatus.FAILED -> if (item.cancelled) DownloadBadge.None else DownloadBadge.Failed
                        else -> DownloadBadge.None
                    }
                    content(entry, badge)
                    DownloadCardOverlays(item, { onRetry(entry) }, { onDelete(entry) })
                }
                if (item.status == DownloadStatus.PENDING || item.cancelled) {
                    Text(
                        text = stringResource(if (item.cancelled) Res.string.batch_status_cancelled else Res.string.downloads_status_pending),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.xsPlus),
                    )
                }
            }
        }
        loadMoreFooter(hasMore, loadingMore, onLoadMore, StaggeredGridItemSpan.FullLine)
    }
}

@Composable
internal fun <T> NovelDownloadColumn(
    entries: List<T>,
    key: (T) -> Any,
    row: (T) -> DownloadRow,
    progress: @Composable (T) -> Int,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onRetry: (T) -> Unit,
    onDelete: (T) -> Unit,
    content: @Composable (T, DownloadRow) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyBox(stringResource(Res.string.downloads_empty))
        return
    }
    val motionScheme = MaterialTheme.motionScheme
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.lg,
            end = Spacing.lg,
            bottom = Spacing.lg + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(entries, key = key) { entry ->
            val item = row(entry)
            Column(modifier = animateFeedItem(Modifier, motionScheme)) {
                Box {
                    content(entry, item)
                    DownloadCardOverlays(item, { onRetry(entry) }, { onDelete(entry) })
                }
                DownloadStatusRow(item) { progress(entry) }
            }
        }
        loadMoreFooter(hasMore, loadingMore, onLoadMore)
    }
}

@Composable
private fun DownloadStatusRow(
    row: DownloadRow,
    modifier: Modifier = Modifier,
    progress: @Composable () -> Int,
) {
    when (row.status) {
        DownloadStatus.PENDING -> Text(
            text = stringResource(Res.string.downloads_status_pending),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(top = Spacing.xs),
        )
        DownloadStatus.DOWNLOADING -> Column(modifier = modifier.fillMaxWidth().padding(top = Spacing.xsPlus)) {
            val percent = progress().coerceIn(0, 100)
            LinearWavyProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(Res.string.downloads_downloading, percent),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        DownloadStatus.FAILED -> Text(
            text = stringResource(if (row.cancelled) Res.string.batch_status_cancelled else Res.string.downloads_failed),
            style = MaterialTheme.typography.labelMedium,
            color = if (row.cancelled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            modifier = modifier.padding(top = Spacing.xs),
        )
        else -> {}
    }
}

@Composable
private fun BoxScope.DownloadCardOverlays(
    row: DownloadRow,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    if (row.canRetry) {
        OverlayCircleButton(
            icon = Icons.Filled.Refresh,
            contentDescription = stringResource(Res.string.downloads_retry),
            onClick = onRetry,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
    if (row.canRemove || row.canCancel) {
        OverlayCircleButton(
            icon = Icons.Filled.Close,
            contentDescription = stringResource(if (row.canCancel) Res.string.update_action_cancel_download else Res.string.cd_delete),
            onClick = onDelete,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

/** 外层 48dp 热区满足 M3 最小触控目标，内层 32dp ImageScrim 视觉圆底。 */
@Composable
private fun OverlayCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.85f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "overlayPressScale",
    )
    Box(
        modifier = modifier
            .size(Sizes.s48)
            .clickable(
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(Sizes.s32)
                .clip(CircleShape)
                .background(ImageScrim)
                .indication(interaction, ripple(bounded = true, color = Color.White)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
fun DownloadFormatBadge(format: String) {
    val info = formatInfo(format) ?: return
    Row(
        modifier = Modifier
            .clip(AppShapes.small)
            .background(ImageScrim)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = info.icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = stringResource(info.labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

/** 格式图标/文案必须与详情页下载弹窗一致。 */
data class FormatInfo(
    val icon: ImageVector,
    val labelRes: UiStringId,
)

fun formatInfo(format: String): FormatInfo? = when (ExportFormat.from(format)) {
    ExportFormat.TXT -> FormatInfo(Icons.Filled.Description, Res.string.downloads_format_txt)
    ExportFormat.EPUB -> FormatInfo(Icons.AutoMirrored.Filled.MenuBook, Res.string.downloads_format_epub)
    ExportFormat.PDF -> FormatInfo(Icons.Filled.PictureAsPdf, Res.string.downloads_format_pdf)
    ExportFormat.MARKDOWN -> FormatInfo(Icons.AutoMirrored.Filled.Notes, Res.string.downloads_format_markdown)
    ExportFormat.DOCX -> FormatInfo(Icons.AutoMirrored.Filled.Article, Res.string.downloads_format_docx)
    ExportFormat.MP4 -> FormatInfo(Icons.Filled.Videocam, Res.string.downloads_format_mp4)
    ExportFormat.GIF -> FormatInfo(Icons.Filled.Gif, Res.string.downloads_format_gif)
    ExportFormat.ZIP -> FormatInfo(Icons.Filled.FolderZip, Res.string.downloads_format_zip)
    null -> if (format == "PIXIV") FormatInfo(Icons.AutoMirrored.Filled.MenuBook, Res.string.downloads_format_pixiv) else null
}
