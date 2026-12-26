package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.RelatedWorks
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.feature.illust.IllustDetailPage
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.detail.*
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
    val cards = desktopCards()
    val animated = work.kind == Kind.UGOIRA
    val inline = onRelated != null
    val loaded = state.work != null
    val page by related.state.collectAsState()
    val menu = requireNotNull(LocalCards.current).menu
    val seed = remember(work.key) {
        previewSeed(work.cover ?: work.pages.firstOrNull(), work.width, work.height, work.title, work.creator.name)
    }
    fun download(format: UgoiraExportFormat) = app.downloadImage(work, format = format)
    IllustDetailPage(
        state, controls, seed, cards, page, onClose.takeUnless { inline }, onComments, ::download,
        onRetry, related::retry, related::more, onOpenRelated = onRelated ?: app::openWork,
        viewerWork = work, imageDescription = work.title, onOpenUrl = app::openCaptionLink,
        relatedError = if (page.failure != null) stringResource(Res.string.load_more_failed_retry) else null,
        gestures = Modifier.contextMenu(loaded && !animated) { menu.show(work, work, work.bookmarked) },
        animation = { AnimatedWork(work, playing = true, modifier = Modifier.fillMaxSize(), inViewer = false) },
        extra = { if (inline) work.seriesId?.let { SeriesLink(work, it) } },
    )
}
