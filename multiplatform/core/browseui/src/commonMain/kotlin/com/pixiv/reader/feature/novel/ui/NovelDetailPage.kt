package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.shared.design.ArtworkImage
import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.detail.state.detailSeriesId
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.heroBoundsModifier
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.layout.*
import com.pixiv.reader.core.ui.component.list.LoadMoreItem
import com.pixiv.reader.core.ui.component.text.CaptionLayout
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun NovelDetailPage(
    state: DetailSnapshot<*>,
    seed: HeroSeed?,
    controls: DetailControls,
    rules: FeedFilter?,
    exports: NovelExports,
    error: String?,
    onRetry: () -> Unit,
    onBack: (() -> Unit)?,
    pages: PageActions,
    onOpenNovel: (Long) -> Unit = pages::openNovel,
    onOpenReader: (Long) -> Unit = pages::openReader,
    onOpenSeries: (Long) -> Unit = pages::openSeries,
    onSearchTag: (String) -> Unit = pages::searchNovelTag,
    onMoreSeries: () -> Unit,
    download: @Composable (dismiss: () -> Unit) -> Unit,
    onComments: () -> Unit,
    count: (Int) -> String,
    onDownloadLongClick: (() -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    menu: Modifier = Modifier,
    messages: @Composable () -> Unit = {},
    list: LazyListState = rememberLazyListState(),
) {
    val id = state.id
    val book = state.work
    val series = book?.detailSeriesId
    var exporting by rememberSaveable(id) { mutableStateOf(false) }
    val controller = rememberBottomBarAutoHideController()
    val style = LocalBottomNavBarStyle.current
    LaunchedEffect(id, style) { controller.show() }
    val directory = state.series
    val chapters = remember(series, directory?.preview, rules) {
        if (series == null || rules == null) emptyList() else directory?.visible(rules).orEmpty()
    }
    val footer: (@Composable () -> Unit)? = if (series != null && directory != null && (directory.loading || directory.hasMore)) {
        {
            LoadMoreItem(
                isLoadingMore = directory.loading, onLoadMore = onMoreSeries, autoLoad = false,
                error = if (directory.failed) stringResource(Res.string.detail_load_retry) else null,
            )
        }
    } else null
    val body: @Composable BoxScope.(Dp) -> Unit = { padding ->
        when {
            book == null && error != null -> ErrorBox(error, onRetry)
            book == null && seed == null -> NovelDetailSkeleton()
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val labels = remember(chapters, count) {
                    chapters.map { NovelChapterInfo(it.id, it.title, count(it.wordCount), count(it.favorites)) }
                }
                NovelDetailLayout(
                    useTabletLayout = onBack != null && maxWidth >= TABLET_WIDTH_DP.dp,
                    tocMaxHeight = maxHeight * NOVEL_TOC_MAX_HEIGHT_FRACTION,
                    seriesNovels = labels, seriesId = series, currentNovelId = id,
                    onOpenSeries = onOpenSeries, onOpenNovel = onOpenNovel, onBack = onBack,
                    seriesFooter = footer,
                    bottomContentPadding = padding, listState = list,
                    banner = { height ->
                        // 固定 Hero 容器，封面加载期间在同一位置用种子垫底。
                        NovelBannerLayout(height, menu.heroBoundsModifier(novelCoverKey(id))) {
                            val cover = seed?.coverUrl?.takeIf(String::isNotBlank)
                            val sameCover = cover != null && cover == book?.cover
                            if (cover != null) ArtworkImage(cover, if (sameCover) book.title else null, Modifier.fillMaxSize())
                            if (book != null && !sameCover) {
                                ArtworkImage(book.cover, book.title, Modifier.fillMaxSize(), transparent = cover != null)
                            }
                        }
                    },
                ) { expandable ->
                    if (book == null) NovelInfoSkeleton(title = seed?.title, author = seed?.author)
                    else {
                        NovelHeader(book, controls, expandable, count, pages::openUser, pages::openIllust, onOpenNovel, onSearchTag, onOpenUrl)
                        NovelActions(exports.summary(), { onOpenReader(id) }, state.percentage)
                        if (series != null && labels.isEmpty()) {
                            footer?.invoke()
                            SeriesMoreRow(series, onOpenSeries)
                        }
                    }
                }
            }
        }
        if (book != null) NovelActionBar(
            novelId = id, seriesId = series,
            privacy = when {
                !controls.bookmarked -> BookmarkPrivacy.NONE
                controls.privateOnly -> BookmarkPrivacy.PRIVATE
                else -> BookmarkPrivacy.PUBLIC
            },
            isBookmarking = controls.bookmarking,
            isWatchlisted = controls.watch.isOn, isWatchlisting = controls.watch.inFlight,
            downloading = exports.active, onBookmark = controls.bookmark, onBookmarkLongClick = controls.edit,
            onWatchlist = controls.toggleWatch, onDownload = { exporting = true }, onDownloadLongClick = onDownloadLongClick,
            onComments = onComments, visible = controller.isVisible || LocalAppTourRevealState.current?.isVisible == true,
            style = style, modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (onBack != null) DetailPageScaffold(controller.connection, snackbarHost = messages, content = body)
    else Box(Modifier.fillMaxSize().nestedScroll(controller.connection)) {
        val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        body(Spacing.lg + computeDetailActionBarBottomPadding(style) + inset)
    }
    if (book != null && exporting) download { exporting = false }
}

@Composable
private fun NovelHeader(
    book: Work,
    controls: DetailControls,
    expandable: Boolean,
    count: (Int) -> String,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenUrl: ((String) -> Unit)?,
) {
    val author = book.creator
    NovelHeaderLayout(
        id = book.id, title = book.title, publishDate = book.date.take(10),
        authorId = author.id.takeIf { it > 0L }, authorName = author.name, avatar = author.avatar,
        words = count(book.wordCount), favorites = count(book.favorites), views = count(book.views),
        allTags = book.tags, onOpenUser = onOpenUser, onSearchTag = onSearchTag,
        isAuthorFollowed = controls.followed, isAuthorFollowing = controls.following,
        onToggleFollowAuthor = controls.follow,
    ) {
        val caption = book.captionHtml ?: book.caption
        if (caption.isNotBlank()) CaptionLayout(
            book.key, caption, expandable, novelIntroStyle(),
            stringResource(Res.string.novel_intro_expand), stringResource(Res.string.novel_intro_collapse),
            onOpenIllust, onOpenNovel, onOpenUser, onOpenUrl,
        )
    }
}
