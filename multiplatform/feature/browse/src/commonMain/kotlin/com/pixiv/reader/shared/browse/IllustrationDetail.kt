package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.ui.component.detail.*
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.layout.*
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.illust.IllustActionBar
import com.pixiv.reader.feature.illust.IllustTitleBar
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun IllustrationDetail(
    work: Work,
    loaded: Boolean,
    onRelated: ((Work) -> Unit)?,
    onComments: () -> Unit,
    onBookmarkOptions: () -> Unit,
    onClose: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    val author = work.creator
    val strings = defaultIllustDetailStrings()
    val animated = work.kind == Kind.UGOIRA
    val count = if (animated) 1 else maxOf(work.pages.size, work.originals.size, 1)
    val pager = rememberPagerState { count }
    val hasPager = animated || work.cover != null || work.pages.isNotEmpty() || work.originals.isNotEmpty()
    val scope = rememberCoroutineScope()
    val related = remember(work.id, app.catalog, prefs.hideAdult, prefs.hideAi, prefs.mutedTags, prefs.blockedUsers) {
        newController(app, Query(Feed.RELATED, id = work.id), prefs)
    }
    val state by related.state.collectAsState()
    LaunchedEffect(loaded, related) { if (loaded) related.load() }
    val items = remember(work.id, state.items) {
        state.items.filter { it.isImage && it.id != work.id }.distinctBy { it.id }
    }
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    val openViewer: (Int) -> Unit = { app.navigate(Destination.Viewer(work, it)) }
    val bookmark = { app.bookmark(work, !work.bookmarked, prefs.privateFavorites) }
    val inline = onRelated != null
    val compact = currentWindowSizeClass() == WindowSizeClass.Compact
    val grid = rememberLazyStaggeredGridState()
    val panel = remember(work.key) { BottomBarPanelState() }
    val controller = rememberBottomBarAutoHideController()
    val style = LocalBottomNavBarStyle.current
    val favoriteScale = rememberFavoriteBounceScale(work.id, work.bookmarked)
    var expanded by remember(work.key) { mutableStateOf(false) }
    val reverse = ViewerPage(work, pager.currentPage, count).image(false)
    val series = work.seriesId?.takeIf { it > 0 }
    var watching by remember(series) { mutableStateOf(ToggleUiState.OFF) }
    LaunchedEffect(series, inline) {
        if (series == null || inline) return@LaunchedEffect
        try {
            val page = app.catalog.fetch(Query(Feed.MANGA_SERIES, id = series))
            if (watching == ToggleUiState.OFF) watching = ToggleUiState.from(page.watched == true)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 查询追更状态失败不影响作品本身。
        }
    }
    val back = {
        when {
            expanded -> expanded = false
            panel.expanded -> panel.dismiss()
            else -> onClose()
        }
    }
    BackHandler(!inline && (expanded || panel.expanded), back)
    fun download(format: ExportFormat) {
        app.runTask {
            app.downloads.enqueue(work, if (animated) format.value.lowercase() else "original")
            app.message(Res.string.desktop_queue_added)
        }
    }
    val body: @Composable () -> Unit = {
        if (!loaded && !hasPager) IllustDetailSkeleton() else {
            IllustDetailGrid(
                currentIllustId = work.id,
                strings = strings,
                hasPager = hasPager,
                canShowRelated = loaded,
                filteredRelated = items,
                hiddenCount = 0,
                relatedId = { it.id },
                animated = { it.kind == Kind.UGOIRA },
                relatedIsLoading = !state.loaded && state.busy,
                relatedIsLoadingMore = state.loaded && state.busy,
                relatedHasMore = state.cursor != null,
                relatedError = if (state.error) stringResource(Res.string.load_more_failed_retry) else null,
                onLoadMoreRelated = { scope.launch { related.load(true) } },
                onRetryRelated = { scope.launch { related.load(state.cursor != null) } },
                gridState = grid,
                bottomContentPadding = if (inline) 0.dp else Spacing.lg + computeDetailActionBarBottomPadding(style),
                modifier = Modifier.fillMaxSize(),
                pager = {
                    val display = LocalIllustDisplayConfig.current
                    val original = display.shouldUseOriginalDetail()
                    val ratios = remember(work.id, original) { mutableStateMapOf<String, Float>() }
                    val index = pager.currentPage.coerceIn(0, count - 1)
                    val current = ViewerPage(work, index, count).image(original)
                    val ratio = current?.let(ratios::get)
                    val fallback = if (work.width > 0 && work.height > 0) work.width.toFloat() / work.height else 1.5f
                    IllustPagerFrame(
                        illustId = work.id,
                        currentPage = index,
                        pageCount = count,
                        effectiveRatio = ratio ?: fallback,
                        containerColor = if (ratio == null) MaterialTheme.colorScheme.surface else Color.Black,
                        placeholderOnly = !loaded,
                        showLoading = false,
                        strings = strings,
                        onOpenViewer = openViewer,
                        onDoubleTapFavorite = if (display.doubleTapBookmark) ({
                            if (!work.bookmarked && !app.busy(work.key)) bookmark()
                        }) else null,
                    ) {
                        if (!loaded) {
                            PixivImage(work.cover, Modifier.fillMaxSize(), work.title, ContentScale.Fit, transparent = true)
                        } else if (animated) {
                            AnimatedWork(work, playing = true, modifier = Modifier.fillMaxSize())
                        } else {
                            HorizontalPager(pager, Modifier.fillMaxSize().contextMenu(loaded) { menu.actions = work }, beyondViewportPageCount = 1) { page ->
                                val url = ViewerPage(work, page, count).image(original)
                                val preview = page == 0 && url != work.cover && work.cover != null && url !in ratios
                                Box(Modifier.fillMaxSize()) {
                                    if (preview) PixivImage(work.cover, Modifier.fillMaxSize(), null, ContentScale.Fit, transparent = true)
                                    PixivImage(
                                        url, Modifier.fillMaxSize(), work.title, ContentScale.Fit,
                                        showProgress = !preview, transparent = true,
                                        onLoaded = { width, height ->
                                            if (url != null && width > 0 && height > 0) ratios[url] = width.toFloat() / height
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                info = {
                    if (!loaded) {
                        IllustInfoSkeleton()
                    } else {
                        IllustInfoLayout(
                            illustId = work.id,
                            title = work.title,
                            authorId = author.id.takeIf { it > 0 },
                            authorName = author.name,
                            avatarUrl = author.avatar,
                            views = app.actions.count(work.views),
                            bookmarks = app.actions.count(work.favorites),
                            pageCount = work.pageCount,
                            allTags = work.tags,
                            strings = strings,
                            onOpenUser = { app.navigate(Destination.Detail(Work(it, Kind.USER, author.name, author, author.avatar))) },
                            onSearchTag = { app.navigate(Destination.Listing(Query(Feed.SEARCH, it))) },
                            onOpenViewer = openViewer,
                            isAuthorFollowed = author.followed,
                            isAuthorFollowing = author.id <= 0 || author.id == account.active?.uid || app.busy("follow:${author.id}"),
                            onToggleFollowAuthor = { app.follow(author) },
                            isBookmarked = work.bookmarked,
                            isBookmarking = app.busy(work.key),
                            onToggleBookmark = bookmark,
                            onBookmarkLongClick = onBookmarkOptions,
                            onDownload = { download(ExportFormat.MP4) },
                            onOpenComments = onComments,
                            onOpenBookmarkUsers = if (work.favorites > 0) ({
                                app.navigate(Destination.Listing(Query(Feed.BOOKMARK_USERS, id = work.id)))
                            }) else null,
                            showActionRow = onRelated != null,
                        ) {
                            WorkCaption(work, expandable = inline || compact)
                            if (inline) work.seriesId?.let { SeriesLink(work, it) }
                        }
                    }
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
    }
    if (inline) {
        body()
        return
    }
    Scaffold(
        topBar = {
            IllustTitleBar(
                onBack = back,
                sessionIndex = 0,
                sessionSize = 1,
                panelState = panel,
                menuExpanded = expanded,
                onMenuChange = { expanded = it },
                loaded = loaded,
                isAnimated = animated,
                isBookmarked = work.bookmarked,
                reverseImageUrl = reverse,
                onDownload = ::download,
                onToggleBookmark = bookmark,
                onOpenBookmarkSettings = onBookmarkOptions,
            )
        },
        contentWindowInsets = WindowInsets.statusBars,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).nestedScroll(controller.connection)) {
            AdaptiveContentBox { body() }
            if (loaded) IllustActionBar(
                isBookmarked = work.bookmarked,
                isBookmarking = app.busy(work.key),
                isPrivateBookmark = app.privateBookmark(work),
                favoriteScale = favoriteScale,
                seriesId = series,
                seriesWatchlistState = watching,
                pageCount = count,
                currentPage = pager.currentPage,
                isAnimated = animated,
                reverseImageUrl = reverse,
                panelState = panel,
                visible = controller.isVisible,
                quickActionsEnabled = !pager.isScrollInProgress && !expanded,
                onSelectPage = { page ->
                    pager.requestScrollToPage(page)
                    grid.requestScrollToItem(0)
                },
                onFullscreen = { openViewer(pager.currentPage) },
                onOpenBookmarkSettings = onBookmarkOptions,
                onToggleBookmark = bookmark,
                onToggleWatchlist = {
                    if (series != null && !watching.inFlight) {
                        val before = watching
                        watching = if (before.isOn) ToggleUiState.TURNING_OFF else ToggleUiState.TURNING_ON
                        app.runTask {
                            try {
                                app.catalog.watch(series, false, !before.isOn)
                                watching = ToggleUiState.from(!before.isOn)
                            } catch (error: Exception) {
                                watching = before
                                throw error
                            }
                        }
                    }
                },
                onDownload = ::download,
                onOpenComments = onComments,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
