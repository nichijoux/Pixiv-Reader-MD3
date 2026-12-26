package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.RelatedWorks
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.feature.illust.IllustDetailPage
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.component.detail.*
import com.pixiv.reader.core.ui.component.layout.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun IllustrationDetail(
    work: Work,
    state: DetailSnapshot<Work>,
    controls: DetailControls,
    related: RelatedWorks<Work>,
    onRelated: ((Work) -> Unit)?,
    onComments: () -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val strings = defaultIllustDetailStrings()
    val animated = work.kind == Kind.UGOIRA
    val inline = onRelated != null
    val loaded = state.work != null
    val page by related.state.collectAsState()
    val menu = LocalCards.current.menu
    val viewer: (Int) -> Unit = { app.navigate(Destination.Viewer(work, it)) }
    val seed = remember(work.key) {
        previewSeed(work.cover ?: work.pages.firstOrNull(), work.width, work.height, work.title, work.creator.name)
    }
    fun download(format: UgoiraExportFormat) = app.downloadImage(work, format = format)
    @Composable
    fun Content(paging: IllustDetailPagingState, padding: Dp) {
        ArtworkContent(
            state, controls, seed, strings, page, Work::id, { it.kind == Kind.UGOIRA }, related::retry, related::more,
            onRetry, { download(UgoiraExportFormat.MP4) }, viewer, onComments,
            app::openUser, app::searchIllustTag, app::openIllust, { app.openBookmarkUsers(work.id) },
            count = app.actions::count, work = work, inline = inline, paging = paging, padding = padding,
            relatedError = if (page.failure != null) stringResource(Res.string.load_more_failed_retry) else null,
            gestures = Modifier.contextMenu(loaded && !animated) { menu.show(work, work, work.bookmarked) },
            image = { url, success, failed ->
                PixivImage(url, Modifier.fillMaxSize(), work.title, ContentScale.Fit,
                    transparent = true, onLoaded = success, onFailed = failed)
            },
            animation = { AnimatedWork(work, playing = true, modifier = Modifier.fillMaxSize(), inViewer = false) },
            onOpenNovel = app::openNovel, onOpenUrl = app::openCaptionLink,
            extra = { if (inline) work.seriesId?.let { SeriesLink(work, it) } },
        ) { item, _, modifier ->
            FeedCard(item, prefs, false, null, onRelated ?: app::openWork, modifier)
        }
    }
    if (inline) key(work.key) { Content(rememberIllustDetailPagingState(state.pages.size), 0.dp) }
    else IllustDetailPage(state, controls, seed, onClose, viewer, onComments, ::download) { _, paging, padding ->
        Content(paging, padding)
    }
}
