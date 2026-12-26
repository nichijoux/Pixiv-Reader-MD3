package com.pixiv.reader.feature.illust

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
fun IllustDetailPage(
    state: DetailSnapshot<*>,
    controls: DetailControls,
    seed: HeroSeed?,
    onBack: () -> Unit,
    onViewer: (Int) -> Unit,
    onComments: () -> Unit,
    onDownload: (UgoiraExportFormat) -> Unit,
    messages: @Composable () -> Unit = {},
    initialId: Long = state.id,
    session: IllustBrowseSession? = null,
    switch: ((Long) -> Unit)? = null,
    cached: (Long) -> HeroSeed? = { null },
    requestFocus: Boolean = false,
    content: @Composable (HeroSeed?, IllustDetailPagingState, Dp) -> Unit,
) {
    val id = state.id
    val work = state.work
    val animated = work?.kind == Kind.UGOIRA
    val ids = remember(session, initialId) { session?.illustIds ?: listOf(initialId) }
    val browser = rememberPagerState(initialPage = (session?.initialIndex ?: 0).coerceIn(ids.indices)) { ids.size }
    val paging = key(id) { rememberIllustDetailPagingState(state.pages.size) }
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
            ) { cover -> content(cover, paging, padding) }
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
