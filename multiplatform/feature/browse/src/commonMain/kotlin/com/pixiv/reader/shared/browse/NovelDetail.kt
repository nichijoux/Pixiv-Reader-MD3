package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.feature.novel.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NovelDetail(
    work: Work,
    state: DetailSnapshot<Work>,
    seed: Work,
    controls: DetailControls,
    list: LazyListState,
    exports: NovelExports,
    onRelated: ((Work) -> Unit)?,
    onSeries: ((Work) -> Unit)?,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onComments: () -> Unit,
    onRetry: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val menu = LocalCards.current.menu
    var download by remember(work.key) { mutableStateOf(false) }
    if (download) DownloadDialog(work) { download = false }
    val preview = seed.cardCover ?: seed.cover
    NovelDetailPage(
        state = state, seed = preview?.let { HeroSeed(it, 0.75f, seed.title, seed.creator.name) },
        controls = controls, rules = remember(prefs) { prefs.feedFilter(Query(Feed.SERIES)) }, exports = exports,
        error = if (state.error == null) null else stringResource(Res.string.detail_load_retry),
        onRetry = onRetry, onBack = onClose.takeIf { onRelated == null },
        onOpenNovel = { id ->
            val chapter = state.series?.preview?.firstOrNull { it.id == id }
            if (chapter == null) app.openDetail(id, Kind.NOVEL)
            else if (id != work.id) onRelated?.invoke(chapter) ?: app.navigate(Destination.Detail(chapter))
        },
        onOpenReader = { app.navigate(Destination.Reader(it, title = work.title)) },
        onOpenUser = { app.openDetail(it, Kind.USER) },
        onOpenSeries = { id ->
            if (onSeries == null) app.navigate(Destination.Listing(Query(Feed.SERIES, id = id)))
            else onSeries(Work(id, Kind.SERIES, work.seriesTitle.orEmpty(), work.creator, novelSeries = true))
        },
        onOpenIllust = { app.openDetail(it, Kind.ILLUST) }, onOpenUrl = app::openCaptionLink,
        onSearchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH_NOVELS, text = it))) },
        onDownload = onDownload, onDownloadLongClick = { download = true }, onComments = onComments,
        count = app.actions::count, list = list, menu = Modifier.contextMenu(state.work != null) { menu.show(work, work, work.bookmarked) },
        image = { url, title, transparent ->
            PixivImage(url, Modifier.fillMaxSize(), title, ContentScale.Crop, transparent = transparent)
        },
    )
}
