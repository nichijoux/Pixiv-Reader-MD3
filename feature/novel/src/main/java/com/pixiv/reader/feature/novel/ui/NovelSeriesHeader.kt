package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.api.model.NovelSeriesDetail
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.text.HtmlCaptionText
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
internal fun SeriesHeader(
    detail: NovelSeriesDetail,
    onOpenAuthor: (Long) -> Unit,
    coverUrl: String?,
    onOpenCover: () -> Unit,
    isAuthorFollowed: Boolean = false,
    isAuthorFollowing: Boolean = false,
    onToggleFollowAuthor: () -> Unit = {},
    isWatchlisted: Boolean = false,
    isWatchlisting: Boolean = false,
    onToggleWatchlist: () -> Unit = {},
    downloading: Boolean = false,
    onDownload: () -> Unit = {},
) {
    NovelSeriesHeaderLayout(
        title = detail.title,
        parts = detail.content_count,
        concluded = detail.is_concluded == true,
        totalWords = detail.total_character_count.takeIf { it > 0 }?.let { formatCountForNovel(it) },
        author = detail.user?.let { CardAuthor(it.name, it.profile_image_urls?.best()) },
        onOpenAuthor = { detail.user?.id?.let(onOpenAuthor) },
        coverUrl = coverUrl,
        onOpenCover = onOpenCover,
        isAuthorFollowed = isAuthorFollowed,
        isAuthorFollowing = isAuthorFollowing,
        onToggleFollowAuthor = onToggleFollowAuthor,
        isWatchlisted = isWatchlisted,
        isWatchlisting = isWatchlisting,
        onToggleWatchlist = onToggleWatchlist,
        downloading = downloading,
        onDownload = onDownload,
        caption = {
            val caption = detail.caption?.takeIf { it.isNotBlank() }
                ?: detail.display_text?.takeIf { it.isNotBlank() }
            if (caption != null) {
                HtmlCaptionText(
                    html = caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.mdPlus),
                )
            }
        },
    )
}
