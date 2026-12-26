package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.interaction.RelationControls
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.layout.AdaptiveBackPage
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.ui.component.text.HtmlCaptionText
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <T : Any> NovelSeriesPage(
    session: SeriesSession<T>,
    onBack: (() -> Unit)?,
    controls: RelationControls,
    cards: WorkCards<T, *>,
    onOpenCover: (T?, String) -> Unit,
    characters: (Int) -> String = cards.characters,
    exports: NovelExports,
    download: @Composable (first: T?, title: String, dismiss: () -> Unit) -> Unit,
    open: (Work) -> Unit = cards.pages::openWork,
    favorite: ((Work, Boolean) -> Unit)? = null,
    tag: (String) -> Unit = cards.pages::searchNovelTag,
    series: (Long) -> Unit = cards.pages::openSeries,
) {
    val target by session.target.collectAsState()
    val detail by session.detail.collectAsState()
    val frame by session.state.collectAsState()
    val page = frame.asPage()
    val token = session.gate.currentToken()
    val current = { session.gate.isCurrent(token) }
    val watching = controls.watchState(target, true, detail?.bookmarked == true)
    val title = detail?.title?.takeIf(String::isNotBlank) ?: stringResource(Res.string.novel_series_title)
    val first = page.items.firstOrNull()
    var showDownload by if (onBack == null) remember(target) { mutableStateOf(false) }
        else rememberSaveable(target) { mutableStateOf(false) }

    val list: @Composable () -> Unit = {
        NovelSeriesListLayout(
            items = page.items,
            key = session.idOf,
            isLoading = page.isLoading,
            isLoadingMore = page.isLoadingMore,
            hasMore = page.hasMore,
            error = page.error,
            onRetry = session::reload,
            onLoadMore = session::more,
            isWatchlisted = watching.isOn,
            isWatchlisting = watching.inFlight,
            onToggleWatchlist = { controls.watch(target, true, !watching.isOn, current) },
            downloading = first == null,
            exportStatus = exports.forSelection(null, target).summary(),
            onDownload = { showDownload = true },
            header = detail?.let { series ->
                @Composable {
                    val author = series.creator
                    val follow = controls.followState(author)
                    NovelSeriesHeaderLayout(
                        title = title,
                        parts = series.pageCount,
                        concluded = series.concluded == true,
                        totalWords = series.wordCount.takeIf { it > 0 }?.let(characters),
                        author = author.takeIf { it.id > 0 }?.let { CardAuthor(it.name, it.avatar) },
                        onOpenAuthor = { cards.pages.openUser(author.id) },
                        coverUrl = series.cover,
                        onOpenCover = { series.cover?.let { onOpenCover(first, it) } },
                        isAuthorFollowed = follow.isOn,
                        isAuthorFollowing = !controls.canFollow(author),
                        onToggleFollowAuthor = { controls.follow(author, current = current) },
                        caption = {
                            val text = series.captionHtml ?: series.caption
                            if (text.isNotBlank()) {
                                HtmlCaptionText(
                                    html = text, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.mdPlus),
                                )
                            }
                        },
                    )
                }
            },
            content = { row, modifier ->
                cards.Card(
                    row, modifier, tag = tag, series = series, open = open,
                    favorite = favorite,
                )
            },
        )
    }
    key(target) {
        if (onBack == null) list()
        else AdaptiveBackPage(title, onBack, TextOverflow.Ellipsis, content = list)
        if (showDownload) download(first, title) { showDownload = false }
    }
}
