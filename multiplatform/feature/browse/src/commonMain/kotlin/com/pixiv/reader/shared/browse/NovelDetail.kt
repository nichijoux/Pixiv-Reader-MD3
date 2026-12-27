package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    onComments: () -> Unit,
    onRetry: () -> Unit,
    onMoreSeries: () -> Unit,
) {
    val app = LocalApp.current
    val menu = requireNotNull(LocalCards.current).menu
    var download by remember(work.key) { mutableStateOf(false) }
    if (download) DownloadDialog(work) { download = false }
    val preview = seed.cardCover ?: seed.cover
    NovelDetailPage(
        state = state, seed = preview?.let { HeroSeed(it, 0.75f, seed.title, seed.creator.name) },
        controls = controls, rules = LocalFeedFilter.current.withoutNovelLanguage(), exports = exports,
        error = if (state.error == null) null else stringResource(Res.string.detail_load_retry),
        onRetry = onRetry, onMoreSeries = onMoreSeries, onBack = onClose.takeIf { onRelated == null },
        onOpenNovel = { id ->
            val chapter = state.series?.preview?.firstOrNull { it.id == id }
            if (chapter == null) app.openNovel(id)
            else if (id != work.id) onRelated?.invoke(chapter) ?: app.openWork(chapter)
        },
        onOpenReader = { app.navigate(Destination.Reader(it, title = work.title)) },
        pages = app,
        onOpenSeries = { id ->
            if (onSeries == null) app.openSeries(id)
            else onSeries(Work(id, Kind.SERIES, work.seriesTitle.orEmpty(), work.creator, novelSeries = true))
        },
        onOpenUrl = app::openCaptionLink,
        download = { dismiss -> NovelExportSheet(work, exports, seriesPage = false, close = dismiss) },
        onDownloadLongClick = { download = true }, onComments = onComments,
        count = app.actions::count, list = list, menu = Modifier.contextMenu(state.work != null) { menu.show(work, work, work.bookmarked) },
    )
}
