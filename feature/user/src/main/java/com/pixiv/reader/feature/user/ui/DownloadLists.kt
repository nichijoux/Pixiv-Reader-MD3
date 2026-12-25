package com.pixiv.reader.feature.user.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.data.DownloadWindow
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.localIllustPages
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.feature.user.data.useLocalImages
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
    IllustDownloadGrid(
        entries = page.entries,
        key = { "${it.targetType}_${it.targetId}_${it.format}_${it.scopeKey}" },
        status = { DownloadStatus.from(it.status) },
        progress = { it.liveProgress(progress) },
        hasMore = page.hasMore,
        loadingMore = loadingMore,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        onDelete = onDelete,
    ) { entry, badge ->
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
            download = badge,
            localOnly = true,
        )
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
    NovelDownloadColumn(
        entries = page.entries,
        key = { "${it.targetType}_${it.targetId}_${it.format}_${it.scopeKey}" },
        status = { DownloadStatus.from(it.status) },
        progress = { it.liveProgress(progress) },
        hasMore = page.hasMore,
        loadingMore = loadingMore,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        onDelete = onDelete,
    ) { entry ->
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
            onToggleFavorite = null,
            localOnly = true,
            onTagClick = {},
            // 下载卡片不展示收藏数（字数保留），封面右上角改挂下载类型胶囊
            showFavoriteCount = false,
            coverBadge = { DownloadFormatBadge(entry.format) },
        )
    }
}
