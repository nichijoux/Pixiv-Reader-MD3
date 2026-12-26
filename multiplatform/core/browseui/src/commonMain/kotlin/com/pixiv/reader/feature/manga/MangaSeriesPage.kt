package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.core.interaction.RelationControls
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.grid.PagedWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : Any> MangaSeriesPage(
    session: SeriesSession<T>,
    controls: RelationControls,
    cards: WorkCards<T, *>,
    allowFavorite: Boolean = true,
    authorId: (T) -> Long?,
    notifications: @Composable (Modifier) -> Unit = {},
) {
    val detail by session.detail.collectAsState()
    val frame by session.state.collectAsState()
    val page = frame.asPage()
    val series = detail
    val target by session.target.collectAsState()
    val watching = controls.watchState(target, false, series?.bookmarked == true)
    MangaSeriesScaffold(cards.pages.back, notifications) { modifier ->
        PullToRefreshBox(frame.refreshing, session::reload, modifier.fillMaxSize()) {
            when {
                page.isLoading && series == null -> IllustWaterfallSkeleton(
                    minColumnWidth = 160.dp, header = { MangaSeriesHeaderSkeleton() },
                )
                page.error != null && series == null -> ErrorBox(page.error, session::reload)
                else -> MangaSeriesLayout(
                    coverUrl = series?.cover,
                    title = series?.title.orEmpty(),
                    caption = series?.captionHtml ?: series?.caption,
                    authorId = series?.creator?.id?.takeIf { it > 0 } ?: page.items.firstOrNull()?.let(authorId),
                    authorName = series?.creator?.name.orEmpty(),
                    authorAvatarUrl = series?.creator?.avatar,
                    chapters = series?.pageCount ?: 0,
                    isWatchlisted = watching.isOn,
                    isWatchlisting = watching.inFlight,
                    onToggleWatchlist = { controls.watch(target, false, !watching.isOn, alwaysNotify = true) },
                    onOpenIllust = cards.pages::openIllust,
                    onOpenUser = cards.pages::openUser,
                ) { header ->
                    val bottom = LocalNavBarBottomPadding.current +
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    PagedWaterfallGrid(
                        page = page, key = session.idOf, columns = rememberWaterfallGridCells(160.dp),
                        contentPadding = PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + bottom),
                        pinchEnabled = true, header = header, onLoadMore = session::more,
                    ) { row, visible ->
                        cards.Card(row, visible = { visible }, allowFavorite = allowFavorite)
                    }
                }
            }
        }
    }
}
