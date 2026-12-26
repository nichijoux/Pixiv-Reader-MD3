package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.cardWork
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.network.model.image
import com.pixiv.reader.core.network.model.novel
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
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.localIllustPages
import com.pixiv.reader.feature.user.data.useLocalImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DownloadEntryEntity.liveProgress(progressState: State<Map<DownloadTaskKey, Int>>): Int {
    val value by remember(this, progressState) {
        val key = DownloadTaskKey(this)
        derivedStateOf(structuralEqualityPolicy()) { progressState.value[key] ?: progress }
    }
    return value
}

internal fun DownloadEntryEntity.itemKey() = "${targetType}_${targetId}_${format}_$scopeKey"

@Composable
internal fun DownloadCard(
    pages: PageActions,
    entry: DownloadEntryEntity,
    badge: DownloadBadge,
    formatBadge: (@Composable () -> Unit)?,
    onOpen: () -> Unit,
) {
    if (entry.targetType == "novel") {
        val title = entry.title ?: stringResource(R.string.untitled)
        val card = remember(entry, title) {
            val fallback = NovelCardData(
                id = entry.targetId, title = title, coverUrl = entry.coverUrl, authorId = entry.authorId ?: 0L,
                authorName = entry.authorName.orEmpty(), authorAvatarUrl = entry.authorAvatarUrl,
                publishDate = entry.publishDate, seriesTitle = entry.seriesTitle, seriesId = entry.seriesId,
                favoriteCount = entry.favoriteCount, wordCount = entry.wordCount,
            )
            StoredPayload(entry.targetId, title, entry.coverUrl, entry.payloadJson).novel(
                fallback = fallback, includeAccountState = true,
            )
        }
        val row = remember(card) { UserEntry(card.cardWork(), null) }
        userCards(pages).Card(row, localOnly = true, badge = formatBadge, open = { onOpen() })
    } else {
        val image = remember(entry) {
            StoredPayload(entry.targetId, entry.title, entry.coverUrl, entry.payloadJson).image(
                width = entry.width, height = entry.height, includeAccountState = true,
            )
        }
        illustCards(pages).Card(
            image, height = 150.dp, localOnly = true, download = badge, open = { onOpen() },
            cover = if (!entry.useLocalImages()) null else { modifier ->
                pixivCardResources.image(localIllustCover(entry), image.title.orEmpty(), modifier)
            },
        )
    }
}

@Composable
private fun localIllustCover(entry: DownloadEntryEntity): String? {
    val context = LocalContext.current
    val cover by produceState<String?>(null, entry) {
        value = withContext(Dispatchers.IO) {
            val first = localIllustPages(context.filesDir, entry, coverOnly = true).pages.firstOrNull()
            first?.let { Uri.fromFile(it.file).toString() }
        }
    }
    return cover
}
