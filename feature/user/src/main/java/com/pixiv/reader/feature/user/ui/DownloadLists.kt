package com.pixiv.reader.feature.user.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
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
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.localIllustPages
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.feature.user.data.useLocalImages
import com.pixiv.reader.core.data.DownloadWindow
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun DownloadEntryEntity.liveProgress(progressState: State<Map<DownloadTaskKey, Int>>): Int {
    val value by remember(this, progressState) {
        val key = DownloadTaskKey(this)
        derivedStateOf(structuralEqualityPolicy()) { (progressState.value[key] ?: progress).coerceIn(0, 100) }
    }
    return value
}

@Composable
internal fun IllustDownloadList(
    page: DownloadWindow,
    progress: State<Map<DownloadTaskKey, Int>>,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenLocalIllust: (Long) -> Unit,
    onOpenFile: (DownloadEntryEntity) -> Unit,
    onRetry: (DownloadEntryEntity) -> Unit,
    onDelete: (DownloadEntryEntity) -> Unit,
) {
    if (page.entries.isEmpty()) {
        EmptyBox(stringResource(R.string.downloads_empty_illust))
        return
    }
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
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
        items(page.entries, key = { "${it.targetType}_${it.targetId}_${it.format}_${it.scopeKey}" }) { entry ->
            Column(modifier = animateFeedItem(Modifier, motionScheme)) {
                Box {
                    IllustCard(
                        coverPreview = if (entry.useLocalImages()) { { localIllustCover(entry) } } else null,
                        illust = remember(entry) {
                            restoreIllust(entry.payloadJson, entry.targetId, entry.title, entry.coverUrl, entry.width, entry.height)
                        },
                        onClick = {
                            when {
                                entry.useLocalImages() -> onOpenLocalIllust(entry.targetId)
                                entry.targetType == "ugoira" && entry.status == DownloadEntryEntity.STATUS_DONE -> onOpenFile(entry)
                                else -> onOpenIllust(entry.targetId)
                            }
                        },
                        download = when (DownloadStatus.from(entry.status)) {
                            DownloadStatus.DOWNLOADING -> DownloadBadge.Running(entry.liveProgress(progress) / 100f)
                            DownloadStatus.FAILED -> DownloadBadge.Failed
                            else -> DownloadBadge.None
                        },
                    )
                    DownloadCardOverlays(entry = entry, onRetry = onRetry, onDelete = onDelete)
                }
                if (entry.status == DownloadEntryEntity.STATUS_PENDING) {
                    Text(
                        text = stringResource(R.string.downloads_status_pending),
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
        loadMoreFooter(page.hasMore, loadingMore, onLoadMore, StaggeredGridItemSpan.FullLine)
    }
}

@Composable
private fun localIllustCover(entry: DownloadEntryEntity): String? {
    val context = LocalContext.current
    val cover by produceState<String?>(null, entry.targetId, entry.status, entry.payloadJson) {
        value = withContext(Dispatchers.IO) {
            val first = localIllustPages(context.filesDir, entry, coverOnly = true).pages.firstOrNull()
            first?.let { Uri.fromFile(it.file).toString() }
        }
    }
    return cover
}

// ── 小说：NovelCard ──────────────────────────────────────────────────────────

@Composable
internal fun NovelDownloadList(
    page: DownloadWindow,
    progress: State<Map<DownloadTaskKey, Int>>,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpen: (DownloadEntryEntity) -> Unit,
    onRetry: (DownloadEntryEntity) -> Unit,
    onDelete: (DownloadEntryEntity) -> Unit,
) {
    if (page.entries.isEmpty()) {
        EmptyBox(stringResource(R.string.downloads_empty))
        return
    }
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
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
        items(page.entries, key = { "${it.targetType}_${it.targetId}_${it.format}_${it.scopeKey}" }) { entry ->
            Column(modifier = animateFeedItem(Modifier, motionScheme)) {
                Box {
                    val title = entry.title ?: stringResource(R.string.untitled)
                    val card = remember(entry, title) {
                        restoreNovelCardData(
                            entry.payloadJson,
                            fallbackId = entry.targetId,
                            fallbackTitle = title,
                            fallbackCoverUrl = entry.coverUrl,
                            // 快照缺键回填实体旧字段（旧条目 payloadJson 为 null 时的结构字段快照）
                            fallbackAuthorName = entry.authorName,
                            fallbackAuthorAvatarUrl = entry.authorAvatarUrl,
                            fallbackPublishDate = entry.publishDate,
                            fallbackSeriesTitle = entry.seriesTitle,
                            fallbackSeriesId = entry.seriesId,
                            fallbackFavoriteCount = entry.favoriteCount,
                            fallbackWordCount = entry.wordCount,
                        )
                    }
                    NovelCard(
                        novel = card,
                        onClick = { onOpen(entry) },
                        onOpenAuthor = {},
                        onToggleFavorite = {},
                        onTagClick = {},
                        // 下载卡片不展示收藏数（字数保留），封面右上角改挂下载类型胶囊
                        showFavoriteCount = false,
                        coverBadge = { DownloadFormatBadge(entry.format) },
                    )
                    DownloadCardOverlays(entry = entry, onRetry = onRetry, onDelete = onDelete)
                }
                DownloadStatusRow(entry, progress)
            }
        }
        loadMoreFooter(page.hasMore, loadingMore, onLoadMore)
    }
}

@Composable
private fun DownloadStatusRow(
    entry: DownloadEntryEntity,
    progress: State<Map<DownloadTaskKey, Int>>,
    modifier: Modifier = Modifier,
) {
    when (DownloadStatus.from(entry.status)) {
        DownloadStatus.PENDING -> Text(
            text = stringResource(R.string.downloads_status_pending),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(top = Spacing.xs),
        )
        DownloadStatus.DOWNLOADING -> Column(modifier = modifier.fillMaxWidth().padding(top = Spacing.xsPlus)) {
            val percent = entry.liveProgress(progress)
            LinearWavyProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.downloads_downloading, percent),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        DownloadStatus.FAILED -> Text(
            text = stringResource(R.string.downloads_failed),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.padding(top = Spacing.xs),
        )
        else -> {}
    }
}

@Composable
private fun BoxScope.DownloadCardOverlays(
    entry: DownloadEntryEntity,
    onRetry: (DownloadEntryEntity) -> Unit,
    onDelete: (DownloadEntryEntity) -> Unit,
) {
    if (entry.status == DownloadEntryEntity.STATUS_FAILED) {
        OverlayCircleButton(
            icon = Icons.Filled.Refresh,
            contentDescription = stringResource(R.string.downloads_retry),
            onClick = { onRetry(entry) },
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
    OverlayCircleButton(
        icon = Icons.Filled.Close,
        contentDescription = stringResource(R.string.cd_delete),
        onClick = { onDelete(entry) },
        modifier = Modifier.align(Alignment.TopEnd),
    )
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

// ── 数据转换（见 SnapshotRestore.kt） ────────────────────────────────────────

@Composable
private fun DownloadFormatBadge(format: String) {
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
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

/** 格式图标/文案必须与详情页下载弹窗一致。 */
internal data class FormatInfo(
    val icon: ImageVector,
    val labelRes: Int,
)

internal fun formatInfo(format: String): FormatInfo? = when (ExportFormat.from(format)) {
    ExportFormat.TXT -> FormatInfo(Icons.Filled.Description, R.string.downloads_format_txt)
    ExportFormat.EPUB -> FormatInfo(Icons.AutoMirrored.Filled.MenuBook, R.string.downloads_format_epub)
    ExportFormat.PDF -> FormatInfo(Icons.Filled.PictureAsPdf, R.string.downloads_format_pdf)
    ExportFormat.MARKDOWN -> FormatInfo(Icons.AutoMirrored.Filled.Notes, R.string.downloads_format_markdown)
    ExportFormat.DOCX -> FormatInfo(Icons.AutoMirrored.Filled.Article, R.string.downloads_format_docx)
    ExportFormat.MP4 -> FormatInfo(Icons.Filled.Videocam, R.string.downloads_format_mp4)
    ExportFormat.GIF -> FormatInfo(Icons.Filled.Gif, R.string.downloads_format_gif)
    ExportFormat.ZIP -> FormatInfo(Icons.Filled.FolderZip, R.string.downloads_format_zip)
    null -> null
}
