package com.pixiv.reader.feature.user.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.feature.user.state.DownloadsViewModel
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.database.entity.ExportOpenMethod
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.google.gson.Gson
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import java.io.File
import kotlinx.coroutines.launch

/** Gson 线程安全但创建有开销，整个模块共享一个实例。 */
private val PAYLOAD_GSON = Gson()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenLocalReader: (DownloadEntryEntity) -> Unit,
    onRetry: (DownloadEntryEntity) -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val visibleBatches by viewModel.visibleBatches.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notificationHostState = rememberNotificationHostState()
    val openFailedMessage = stringResource(R.string.downloads_open_failed)
    val deleteBlockedMessage = stringResource(R.string.downloads_delete_blocked_by_batch)
    val showOpenFailed: () -> Unit = {
        scope.launch { notificationHostState.show(openFailedMessage, NotificationType.Error) }
    }
    var pendingDelete by remember { mutableStateOf<DownloadEntryEntity?>(null) }
    var queueFilter by rememberSaveable { mutableStateOf(DownloadQueueFilter.ALL) }
    var completedQuery by rememberSaveable { mutableStateOf("") }
    var completedFormat by rememberSaveable { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(pageCount = { DownloadFilter.entries.size })
    val downloadsByType = remember(entries) {
        entries.filter { it.targetType in DOWNLOAD_TARGET_TYPES }
            .groupBy { if (it.targetType == "novel") DownloadFilter.NOVEL else DownloadFilter.ILLUST }
            .mapValues { (_, values) -> values.sortedBy { downloadQueuePriority(it.status) } }
    }

    Scaffold(
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            BackTopAppBar(title = stringResource(R.string.downloads_title), onBack = onBack)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                BatchDownloadBannerList(
                    batches = visibleBatches,
                    onCancel = viewModel::cancelBatch,
                    onRetryFailed = viewModel::retryFailedBatch,
                    onResumePaused = viewModel::resumePausedBatch,
                    onDismiss = viewModel::dismissBatch,
                )
                SegmentedPager(
                    tabs = DownloadFilter.entries,
                    onSelect = {},
                    tabLabel = { it.labelRes },
                    state = pagerState,
                    pagerModifier = Modifier.weight(1f),
                    between = {
                        val entriesForTab = downloadsByType[DownloadFilter.entries[pagerState.currentPage]].orEmpty()
                        DownloadQueueControls(
                            selected = queueFilter,
                            onSelect = { queueFilter = it },
                            completedQuery = completedQuery,
                            onQueryChange = { completedQuery = it },
                            formats = availableDownloadFormats(entriesForTab),
                            selectedFormat = completedFormat,
                            onFormatSelect = { completedFormat = it },
                        )
                    },
                    pageContent = { _, tab ->
                        val entriesForTab = downloadsByType[tab].orEmpty()
                        val visibleEntries = remember(entriesForTab, queueFilter, completedQuery, completedFormat) {
                            val format = completedFormat?.takeIf { it in availableDownloadFormats(entriesForTab) }
                            val query = completedQuery.trim()
                            entriesForTab.filter { entry ->
                                when (queueFilter) {
                                    DownloadQueueFilter.ALL -> true
                                    DownloadQueueFilter.ACTIVE -> downloadQueuePriority(entry.status) == 0
                                    DownloadQueueFilter.FAILED -> entry.status == DownloadEntryEntity.STATUS_FAILED
                                    DownloadQueueFilter.DONE -> entry.status == DownloadEntryEntity.STATUS_DONE &&
                                        (format == null || entry.format == format) && entry.matchesDownloadQuery(query)
                                }
                            }
                        }
                        if (visibleEntries.isEmpty() && queueFilter != DownloadQueueFilter.ALL) {
                            EmptyBox(stringResource(R.string.downloads_filter_empty))
                            return@SegmentedPager
                        }
                        when (tab) {
                            DownloadFilter.ILLUST -> IllustDownloadList(
                                entries = visibleEntries,
                                onOpenIllust = onOpenIllust,
                                onOpenFile = { entry ->
                                    if (!openWithSystemApp(context, entry)) showOpenFailed()
                                },
                                onRetry = onRetry,
                                onDelete = { entry ->
                                    if (entry.activeBatchId != null) {
                                        scope.launch { notificationHostState.show(deleteBlockedMessage, NotificationType.Info) }
                                    } else {
                                        pendingDelete = entry
                                    }
                                },
                            )
                            DownloadFilter.NOVEL -> NovelDownloadList(
                                entries = visibleEntries,
                                context = context,
                                onOpen = { entry ->
                                    if (entry.status != DownloadEntryEntity.STATUS_DONE) {
                                        onOpenNovel(entry.targetId)
                                    } else {
                                        when (ExportFormat.from(entry.format)?.openMethod) {
                                            ExportOpenMethod.IN_APP -> onOpenLocalReader(entry)
                                            ExportOpenMethod.SYSTEM ->
                                                if (!openWithSystemApp(context, entry)) showOpenFailed()
                                            else -> onOpenNovel(entry.targetId)
                                        }
                                    }
                                },
                                onRetry = onRetry,
                                onDelete = { entry ->
                                    if (entry.activeBatchId != null) {
                                        scope.launch { notificationHostState.show(deleteBlockedMessage, NotificationType.Info) }
                                    } else {
                                        pendingDelete = entry
                                    }
                                },
                            )
                        }
                    },
                )
            }
        }
    }

    pendingDelete?.let { entry ->
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete_title),
            message = stringResource(R.string.downloads_delete_message, entry.title.orEmpty()),
            confirmText = stringResource(com.pixiv.reader.core.ui.R.string.common_delete),
            onConfirm = {
                viewModel.delete(entry) {
                    scope.launch { notificationHostState.show(deleteBlockedMessage, NotificationType.Info) }
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

private enum class DownloadQueueFilter(val labelRes: Int) {
    ALL(R.string.downloads_queue_all),
    ACTIVE(R.string.downloads_queue_active),
    FAILED(R.string.downloads_queue_failed),
    DONE(R.string.downloads_queue_done),
}

private val DOWNLOAD_TARGET_TYPES = setOf("illust", "ugoira", "novel")

private fun downloadQueuePriority(status: String): Int = when (DownloadStatus.from(status)) {
    DownloadStatus.PENDING, DownloadStatus.DOWNLOADING -> 0
    DownloadStatus.FAILED -> 1
    DownloadStatus.DONE -> 2
}

private fun availableDownloadFormats(entries: List<DownloadEntryEntity>): List<String> = entries
    .asSequence()
    .filter { it.status == DownloadEntryEntity.STATUS_DONE }
    .map { it.format }
    .distinct()
    .sorted()
    .toList()

private fun DownloadEntryEntity.matchesDownloadQuery(query: String): Boolean {
    if (query.isEmpty() || title?.contains(query, ignoreCase = true) == true ||
        authorName?.contains(query, ignoreCase = true) == true || authorId?.toString() == query
    ) return true
    if (targetType != "novel" || payloadJson == null) return false
    val card = restoreNovelCardData(payloadJson, PAYLOAD_GSON, targetId, title, coverUrl)
    return card.title.contains(query, ignoreCase = true) || card.authorName.contains(query, ignoreCase = true)
}

@Composable
private fun DownloadQueueControls(
    selected: DownloadQueueFilter,
    onSelect: (DownloadQueueFilter) -> Unit,
    completedQuery: String,
    onQueryChange: (String) -> Unit,
    formats: List<String>,
    selectedFormat: String?,
    onFormatSelect: (String?) -> Unit,
) {
    val padding = PaddingValues(horizontal = Spacing.lg)
    LazyRow(contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items(DownloadQueueFilter.entries) { filter ->
            FilterChip(
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(filter.labelRes)) },
            )
        }
    }
    if (selected != DownloadQueueFilter.DONE) return
    OutlinedTextField(
        value = completedQuery,
        onValueChange = onQueryChange,
        label = { Text(stringResource(R.string.downloads_search_completed)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
    )
    if (formats.size < 2) return
    LazyRow(contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        item {
            FilterChip(
                selected = selectedFormat !in formats,
                onClick = { onFormatSelect(null) },
                label = { Text(stringResource(R.string.downloads_all_formats)) },
            )
        }
        items(formats) { format ->
            val label = formatInfo(format)?.let { stringResource(it.labelRes) }
                ?: format.ifBlank { stringResource(R.string.downloads_format_image) }
            FilterChip(
                selected = selectedFormat == format,
                onClick = { onFormatSelect(format.takeUnless { it == selectedFormat }) },
                label = { Text(label) },
            )
        }
    }
}

// ── 插画：IllustCard 瀑布流 ─────────────────────────────────────────────────

/**
 * 动图（targetType=ugoira）已完成条目点击用系统应用打开产物（MP4 播放 / ZIP 解压分享），
 * 未完成 / 插画条目点击进作品详情。
 */
@Composable
private fun IllustDownloadList(
    entries: List<DownloadEntryEntity>,
    onOpenIllust: (Long) -> Unit,
    onOpenFile: (DownloadEntryEntity) -> Unit,
    onRetry: (DownloadEntryEntity) -> Unit,
    onDelete: (DownloadEntryEntity) -> Unit,
) {
    if (entries.isEmpty()) {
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
        items(entries, key = { "${it.targetType}_${it.targetId}_${it.format}" }) { entry ->
            Column(
                modifier = Modifier.animateItem(
                    fadeInSpec = motionScheme.fastEffectsSpec<Float>(),
                    placementSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                ),
            ) {
                Box {
                    IllustCard(
                        illust = restoreIllust(
                            entry.payloadJson,
                            entry.targetId,
                            entry.title,
                            entry.coverUrl,
                            entry.width,
                            entry.height,
                        ),
                        onClick = {
                            if (entry.targetType == "ugoira" && entry.status == DownloadEntryEntity.STATUS_DONE) onOpenFile(entry)
                            else onOpenIllust(entry.targetId)
                        },
                        // failed 停住最后进度并标红；待同步无进度；done 恢复标题
                        download = when (DownloadStatus.from(entry.status)) {
                            DownloadStatus.DOWNLOADING -> DownloadBadge.Running(entry.progress.coerceIn(0, 100) / 100f)
                            DownloadStatus.FAILED -> DownloadBadge.Failed
                            else -> DownloadBadge.None
                        },
                    )
                    if (entry.status == DownloadEntryEntity.STATUS_FAILED) {
                        RetryOverlay(
                            modifier = Modifier.align(Alignment.TopStart),
                            onRetry = { onRetry(entry) },
                        )
                    }
                    DeleteOverlay(
                        modifier = Modifier.align(Alignment.TopEnd),
                        onDelete = { onDelete(entry) },
                    )
                }
                // 待同步：断网排队，联网自动开始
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
    }
}

// ── 小说：NovelCard ──────────────────────────────────────────────────────────

@Composable
private fun NovelDownloadList(
    entries: List<DownloadEntryEntity>,
    context: Context,
    onOpen: (DownloadEntryEntity) -> Unit,
    onRetry: (DownloadEntryEntity) -> Unit,
    onDelete: (DownloadEntryEntity) -> Unit,
) {
    if (entries.isEmpty()) {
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
        items(entries, key = { "${it.targetType}_${it.targetId}_${it.format}_${it.scopeKey}" }) { entry ->
            Column(
                modifier = Modifier.animateItem(
                    fadeInSpec = motionScheme.fastEffectsSpec<Float>(),
                    placementSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                ),
            ) {
                Box {
                    val card = restoreNovelCardData(
                        entry.payloadJson,
                        PAYLOAD_GSON,
                        entry.targetId,
                        entry.title ?: context.getString(R.string.untitled),
                        entry.coverUrl,
                        // 快照缺键回填实体旧字段（旧条目 payloadJson 为 null 时的结构字段快照）
                        fallbackAuthorName = entry.authorName,
                        fallbackAuthorAvatarUrl = entry.authorAvatarUrl,
                        fallbackPublishDate = entry.publishDate,
                        fallbackSeriesTitle = entry.seriesTitle,
                        fallbackSeriesId = entry.seriesId,
                        fallbackFavoriteCount = entry.favoriteCount,
                        fallbackWordCount = entry.wordCount,
                    )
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
                    if (entry.status == DownloadEntryEntity.STATUS_FAILED) {
                        RetryOverlay(
                            modifier = Modifier.align(Alignment.TopStart),
                            onRetry = { onRetry(entry) },
                        )
                    }
                    DeleteOverlay(
                        modifier = Modifier.align(Alignment.TopEnd),
                        onDelete = { onDelete(entry) },
                    )
                }
                DownloadStatusRow(entry)
            }
        }
    }
}

@Composable
private fun DownloadStatusRow(
    entry: DownloadEntryEntity,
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
            LinearWavyProgressIndicator(
                progress = { entry.progress.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.downloads_downloading, entry.progress.coerceIn(0, 100)),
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
private fun DeleteOverlay(
    modifier: Modifier = Modifier,
    onDelete: () -> Unit,
) {
    OverlayCircleButton(
        icon = Icons.Filled.Close,
        contentDescription = stringResource(R.string.cd_delete),
        onClick = onDelete,
        modifier = modifier,
    )
}

@Composable
private fun RetryOverlay(
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
) {
    OverlayCircleButton(
        icon = Icons.Filled.Refresh,
        contentDescription = stringResource(R.string.downloads_retry),
        onClick = onRetry,
        modifier = modifier,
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
private data class FormatInfo(
    val icon: ImageVector,
    val labelRes: Int,
)

private fun formatInfo(format: String): FormatInfo? = when (ExportFormat.from(format)) {
    ExportFormat.TXT -> FormatInfo(Icons.Filled.Description, R.string.downloads_format_txt)
    ExportFormat.EPUB -> FormatInfo(Icons.AutoMirrored.Filled.MenuBook, R.string.downloads_format_epub)
    ExportFormat.PDF -> FormatInfo(Icons.Filled.PictureAsPdf, R.string.downloads_format_pdf)
    ExportFormat.MARKDOWN -> FormatInfo(Icons.AutoMirrored.Filled.Notes, R.string.downloads_format_markdown)
    ExportFormat.DOCX -> FormatInfo(Icons.AutoMirrored.Filled.Article, R.string.downloads_format_docx)
    ExportFormat.MP4 -> FormatInfo(Icons.Filled.Videocam, R.string.downloads_format_mp4)
    ExportFormat.ZIP -> FormatInfo(Icons.Filled.FolderZip, R.string.downloads_format_zip)
    null -> null
}

private fun openWithSystemApp(context: Context, entry: DownloadEntryEntity): Boolean {
    val path = entry.localPath ?: return false
    // MediaStore uri（content://media/...）不含文件名，mime 用索引 format 字段推断
    val mime = ExportFormat.from(entry.format)?.mime
        ?: MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase()) ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW)
    if (path.startsWith("content://")) {
        intent.setDataAndType(Uri.parse(path), mime)
    } else {
        val file = File(path)
        if (!file.exists()) return false
        intent.setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file), mime)
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching { context.startActivity(intent) }.isSuccess
}
