package com.pixiv.reader.feature.illust

import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.core.ui.component.detail.ArtworkContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.detailPage
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSession
import com.pixiv.reader.core.ui.component.detail.IllustDetailPagingState
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.focusable
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.IllustBrowsePages
import com.pixiv.reader.core.ui.component.detail.IllustSwipePreviewPage
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.detail.rememberFavoriteBounceScale
import com.pixiv.reader.core.ui.component.detail.rememberIllustDetailPagingState
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelState
import com.pixiv.reader.core.ui.component.layout.DetailPageScaffold
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.rememberBottomBarAutoHideController
import kotlinx.coroutines.launch

@Composable
fun <T : Any> IllustDetailPage(
    state: DetailSnapshot<T>,
    controls: DetailControls,
    seed: HeroSeed?,
    cards: WorkCards<T, *>,
    related: PageSnapshot<T>,
    onBack: (() -> Unit)?,
    onComments: () -> Unit,
    onDownload: (UgoiraExportFormat) -> Unit,
    onRetry: () -> Unit,
    onRetryRelated: () -> Unit,
    onLoadMoreRelated: () -> Unit,
    onOpenIllust: (Long) -> Unit = cards.pages::openIllust,
    onOpenRelated: (Work) -> Unit = cards.pages::openWork,
    onSearchTag: (String) -> Unit = cards.pages::searchIllustTag,
    onBookmarkUsers: (() -> Unit)? = { cards.pages.openBookmarkUsers(state.id) },
    onOpenUrl: ((String) -> Unit)? = null,
    favorite: ((Work, Boolean) -> Unit)? = null,
    relatedHeight: Dp? = null,
    visible: ((T) -> Boolean)? = null,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    error: String? = null,
    relatedError: String? = related.error,
    messages: @Composable () -> Unit = {},
    initialId: Long = state.id,
    session: IllustBrowseSession? = null,
    switch: ((Long) -> Unit)? = null,
    cached: (Long) -> HeroSeed? = { null },
    requestFocus: Boolean = false,
    viewerWork: Work? = state.work,
    placeholder: String? = viewerWork?.cover,
    imageDescription: String? = null,
    animation: (@Composable (Dp) -> Unit)? = null,
    gestures: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
    paging: IllustDetailPagingState = key(state.id) { rememberIllustDetailPagingState(state.pages.size) },
) {
    val id = state.id
    val pages = cards.pages
    val onViewer: (Int) -> Unit = { page -> pages.openViewer(viewerWork ?: detailPage(id, Kind.ILLUST).work, page) }
    val content: @Composable (HeroSeed?, Dp) -> Unit = { cover, padding ->
        ArtworkContent(
            state, controls, cover, strings, related, cards.id, cards.animated, onRetryRelated, onLoadMoreRelated,
            onRetry, { onDownload(UgoiraExportFormat.MP4) }, onViewer, onComments,
            pages::openUser, onSearchTag, onOpenIllust, onBookmarkUsers,
            count = cards.count, work = viewerWork, inline = onBack == null, paging = paging, padding = padding,
            visible = visible, error = error, relatedError = relatedError, placeholder = placeholder,
            imageDescription = imageDescription, gestures = gestures, animation = animation,
            onOpenNovel = pages::openNovel, onOpenUrl = onOpenUrl, extra = extra,
        ) { item, rows, modifier ->
            cards.Card(item, modifier, { rows }, height = relatedHeight, favorite = favorite, open = onOpenRelated)
        }
    }
    if (onBack == null) {
        key(id) { content(seed, 0.dp) }
        return
    }
    val work = state.work
    val animated = work?.kind == Kind.UGOIRA
    val ids = remember(session, initialId) { session?.illustIds ?: listOf(initialId) }
    val browser = rememberPagerState(initialPage = (session?.initialIndex ?: 0).coerceIn(ids.indices)) { ids.size }
    val reverse = state.pages.getOrNull(paging.currentPage)?.image(false) ?: work?.cover
    val panel = remember(id) { BottomBarPanelState() }
    var menu by remember(id) { mutableStateOf(false) }
    val autoHide = rememberBottomBarAutoHideController()
    LaunchedEffect(id, LocalBottomNavBarStyle.current) { autoHide.show() }
    val scale = rememberFavoriteBounceScale(id, controls.bookmarked)
    LaunchedEffect(session, browser.settledPage) {
        val next = ids.getOrNull(browser.settledPage) ?: return@LaunchedEffect
        if (ids.size > 1 && next != id && switch != null) {
            panel.dismiss()
            HeroSeedStore.activate(illustCoverKey(next))
            switch(next)
        }
    }
    val back = {
        when {
            menu -> menu = false
            panel.expanded -> panel.dismiss()
            else -> onBack()
        }
    }
    BackHandler(menu || panel.expanded, back)
    val scope = rememberCoroutineScope()
    val modifier = if (!requestFocus) Modifier else {
        val focus = remember { FocusRequester() }
        LaunchedEffect(focus) { focus.requestFocus() }
        Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Escape -> {
                    back()
                    true
                }
                Key.DirectionRight, Key.DirectionLeft -> {
                    val target = browser.currentPage + if (event.key == Key.DirectionRight) 1 else -1
                    if (panel.expanded || target !in ids.indices) false
                    else {
                        scope.launch { browser.animateScrollToPage(target) }
                        true
                    }
                }
                else -> false
            }
        }.focusRequester(focus).focusable()
    }
    DetailPageScaffold(
        connection = autoHide.connection, modifier = modifier, snackbarHost = messages,
        topBar = {
            IllustTitleBar(
                onBack = back, sessionIndex = browser.currentPage, sessionSize = ids.size,
                panelState = panel, menuExpanded = menu, onMenuChange = { menu = it },
                loaded = work != null, isAnimated = animated, isBookmarked = controls.bookmarked,
                reverseImageUrl = reverse, onDownload = onDownload, onToggleBookmark = controls.bookmark,
                onOpenBookmarkSettings = controls.edit,
            )
        },
    ) { padding ->
        AdaptiveContentBox {
            IllustBrowsePages(
                state = browser, session = session, initialId = initialId, initialSeed = seed, activeId = id,
                preview = { target, cover ->
                    val preview = cover ?: cached(target)
                    IllustSwipePreviewPage(preview, preview?.title)
                },
            ) { cover -> content(cover, padding) }
        }
        if (work != null) IllustActionBar(
            isBookmarked = controls.bookmarked, isBookmarking = controls.bookmarking,
            isPrivateBookmark = controls.privateOnly, favoriteScale = scale,
            seriesId = work.seriesId?.takeIf { it > 0L }, seriesWatchlistState = controls.watch,
            pageCount = state.pages.size, currentPage = paging.currentPage,
            isAnimated = animated, reverseImageUrl = reverse, panelState = panel, visible = autoHide.isVisible,
            quickActionsEnabled = !browser.isScrollInProgress && !paging.pagerState.isScrollInProgress && !menu,
            onSelectPage = paging::jumpToPage, onFullscreen = { onViewer(if (animated) 0 else paging.currentPage) },
            onOpenBookmarkSettings = controls.edit, onToggleBookmark = controls.bookmark,
            onToggleWatchlist = controls.toggleWatch, onDownload = onDownload, onOpenComments = onComments,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
