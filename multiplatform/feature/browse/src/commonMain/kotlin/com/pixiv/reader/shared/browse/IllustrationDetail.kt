package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.RelatedWorks
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.feature.illust.IllustDetailPage
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.ui.WindowSizeClass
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
    val compact = currentWindowSizeClass() == WindowSizeClass.Compact
    val loaded = state.work != null
    val page by related.state.collectAsState()
    val menu = remember(work.key) { WorkMenu() }
    WorkMenuHost(menu)
    val viewer: (Int) -> Unit = { app.navigate(Destination.Viewer(work, it)) }
    val seed = remember(work.key) {
        previewSeed(work.cover ?: work.pages.firstOrNull(), work.width, work.height, work.title, work.creator.name)
    }
    fun download(format: UgoiraExportFormat) {
        app.runTask {
            app.downloads.enqueue(work, if (animated) format.export.value.lowercase() else "original")
            app.message(Res.string.desktop_queue_added)
        }
    }
    @Composable
    fun Content(paging: IllustDetailPagingState, padding: Dp) {
        if (!loaded && state.error != null) {
            ErrorBox(strings.loadRetry, onRetry)
            return
        }
        if (!loaded && seed == null) {
            IllustDetailSkeleton()
            return
        }
        ArtworkContent(
            id = work.id, loaded = loaded, animated = animated, hasPager = seed != null || state.pages.isNotEmpty(),
            seed = seed, strings = strings, paging = paging, inline = inline, padding = padding,
            related = page.asPage(loaded, stringResource(Res.string.load_more_failed_retry), if (loaded) page.items else emptyList()),
            relatedId = Work::id, isAnimated = { it.kind == Kind.UGOIRA },
            onRetryRelated = related::retry, onLoadMoreRelated = related::more,
            bookmarked = controls.bookmarked, bookmarking = controls.bookmarking, privateOnly = controls.privateOnly,
            watch = controls.watch, onWatch = controls.toggleWatch.takeIf { (work.seriesId ?: 0) > 0 },
            onBookmark = controls.bookmark, onEdit = controls.edit,
            onDownload = { download(UgoiraExportFormat.MP4) }, onOpenViewer = viewer, onComments = onComments,
            pager = { doubleTap ->
                ArtworkPager(
                    pages = state.pages, state = paging.pagerState, illustId = work.id,
                    onPageChange = {}, onOpenViewer = viewer, onDoubleTapFavorite = doubleTap,
                    strings = strings, placeholderUrl = work.cover, seed = seed,
                    fallbackRatio = coverAspectRatio(work.width, work.height),
                    gestures = Modifier.contextMenu(loaded && !animated) { menu.actions = work },
                    loadingAnimation = animated, playingAnimation = animated,
                    image = { url, success, failed ->
                        PixivImage(url, Modifier.fillMaxSize(), work.title, ContentScale.Fit,
                            transparent = true, onLoaded = success, onFailed = failed)
                    },
                    animation = { if (animated) AnimatedWork(work, playing = true, modifier = Modifier.fillMaxSize(), inViewer = false) },
                )
            },
            info = { actions ->
                ArtworkInfo(
                    work, strings, app.actions::count, onOpenUser = { app.openDetail(it, Kind.USER) },
                    onSearchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH, it))) },
                    followed = controls.followed, following = controls.following, onFollow = controls.follow,
                    actions = actions, expandable = inline || compact,
                    onOpenIllust = { app.openDetail(it, Kind.ILLUST) }, onOpenNovel = { app.openDetail(it, Kind.NOVEL) },
                    onOpenBookmarkUsers = { app.navigate(Destination.Listing(Query(Feed.BOOKMARK_USERS, id = work.id))) },
                    onOpenUrl = app::openCaptionLink,
                ) { if (inline) work.seriesId?.let { SeriesLink(work, it) } }
            },
            card = { item, modifier ->
                WorkCard(
                    item, menu, prefs.compact, blocked = item.blockKey in prefs.blockedWorks,
                    selected = false, selecting = false, rank = null, following = false,
                    open = onRelated ?: { app.navigate(Destination.Detail(it)) }, modifier = modifier,
                )
            },
        )
    }
    if (inline) key(work.key) { Content(rememberIllustDetailPagingState(state.pages.size), 0.dp) }
    else IllustDetailPage(state, controls, seed, onClose, viewer, onComments, ::download) { _, paging, padding ->
        Content(paging, padding)
    }
}
