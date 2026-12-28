package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.core.ui.component.layout.WorkPane
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.RelationControls
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.RemoteBlocks
import com.pixiv.reader.core.data.UserBlocks
import com.pixiv.reader.core.data.CsrfUnavailableException
import com.pixiv.reader.core.common.model.optional
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.card.seriesInfo
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.component.list.*
import com.pixiv.reader.feature.user.state.UserSection
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.allows
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private fun UserSection.list(manga: Boolean) = when (this) {
    UserSection.ILLUST -> UserList.ILLUSTRATIONS
    UserSection.MANGA -> UserList.MANGA
    UserSection.NOVEL -> UserList.NOVELS
    UserSection.SERIES -> if (manga) UserList.MANGA_SERIES else UserList.NOVEL_SERIES
    UserSection.RELATED -> UserList.RELATED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : WorkEntry, P : Any> UserProfilePage(
    profile: DetailSnapshot<Work>,
    pages: UserPages<T>,
    isSelf: Boolean,
    isLocalBlocked: Boolean,
    controls: RelationControls,
    local: LocalActions,
    blocks: RemoteBlocks,
    source: UserBlocks,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenCover: (String) -> Unit,
    cards: WorkCards<T, *>,
    formatCount: (Long) -> String,
    pane: WorkPane<P>,
    detailPane: @Composable () -> Unit,
    activeBatch: @Composable () -> Boolean,
    excludeAdult: Boolean,
    startBatch: (AuthorInfo, UserBatchOptions) -> Unit,
    initial: UserList = UserList.ILLUSTRATIONS,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    messages: @Composable () -> Unit = {},
    webVersion: Any = Unit,
) {
    val navigation = cards.pages
    val user = profile.work?.takeUnless { it.muted }?.authorInfo?.takeIf { it.id == pages.target }
    val selected = pane.selected.takeIf { user != null }
    val author = profile.work?.creator
    val id = pages.target
    val blockStates by blocks.states.collectAsState()
    var available by remember(id, webVersion) { mutableStateOf(false) }
    val isBlocked = available && blockStates[id]?.isOn == true
    val isBlocking = !available || blockStates[id]?.inFlight == true
    LaunchedEffect(id, source, isSelf, webVersion, user != null) {
        available = false
        if (user != null && !isSelf) available = optional {
            blocks.load(id) { source.isUserBlocked(id) }
        } != null
    }

    fun toggleBlock() {
        if (isBlocking || isSelf || user == null) return
        val enabled = !isBlocked
        controls.submit(failed = { error ->
            if (error is CsrfUnavailableException) {
                available = false
                controls.error(Res.string.user_csrf_unavailable)
            } else controls.error(Res.string.user_block_failed)
        }) {
            blocks.change(id, enabled) { source.changeUserBlock(id, enabled) }.getOrThrow()
            controls.success(if (enabled) Res.string.user_blocked else Res.string.user_unblocked_user)
        }
    }

    fun toggleLocalBlock() {
        if (id <= 0L || isSelf) return
        val enabled = !isLocalBlocked
        controls.submit {
            if (local.filter(FilterTarget.Author(id, author?.name), enabled) != null) {
                controls.success(if (enabled) Res.string.user_local_blocked else Res.string.user_local_unblocked)
            }
        }
    }

    val onOpenUserBookmarks = { navigation.openList(UserList.BOOKMARKS.feed, pages.target) }
    val onOpenUserFollowing = { navigation.openList(UserList.FOLLOWING.feed, pages.target) }
    var showBatchSheet by rememberSaveable(pages.target) { mutableStateOf(false) }
    var showBlockConfirm by remember(user?.id, isBlocked) { mutableStateOf(false) }
    LaunchedEffect(user?.id, profile.loading) { if (!profile.loading && user == null) pane.close() }
    val sections = UserSection.entries
    val pagerState = rememberPagerState(
        initialPage = sections.indexOfFirst { it.list(false) == initial }.coerceAtLeast(0),
        pageCount = { sections.size },
    )
    val scope = rememberCoroutineScope()

    val confirmedZeroWorks = user?.hasNoWorks == true
    val openBatch = { showBatchSheet = true }
    val actions = userDetailActions(
        detailOpen = selected != null,
        confirmedZeroWorks = confirmedZeroWorks,
        onOpenBookmarks = onOpenUserBookmarks,
        onOpenFollowing = onOpenUserFollowing,
        onDownload = openBatch,
    )
    ListDetailScaffold(
        selected = selected,
        onClose = pane::close,
        onBack = pane::back,
        topBar = {
            UserPageTopBar(
                title = user?.name ?: stringResource(Res.string.user_title_default),
                onBack = detailPaneBackAction(selected, onBack),
                hasUser = user != null,
                isSelf = isSelf,
                isLocalBlocked = isLocalBlocked,
                confirmedZeroWorks = confirmedZeroWorks,
                onToggleLocalBlock = ::toggleLocalBlock,
                onDownload = openBatch.takeIf { actions.isEmpty() },
            )
        },
        snackbarHost = messages,
        listContent = { detailPaneEnabled ->
            val open: (Work) -> Unit = { work ->
                pane.openWork(work, detailPaneEnabled, navigation, previewSeries = true)
            }
            when {
                profile.loading && user == null -> UserProfileSkeleton()
                profile.error != null && profile.error !is NoSuchElementException && user == null ->
                    ErrorBox(profile.error?.message, onRetry)
                user == null -> EmptyBox(stringResource(Res.string.user_not_found))
                else -> {
                    val detail = checkNotNull(user)
                    UserSectionLayout(
                        pagerState = pagerState,
                        actions = actions,
                        onSelect = { tab, manga -> pages.select(tab.list(manga)) },
                        profile = {
                            val creator = checkNotNull(author)
                            val follow = controls.followState(creator)
                            UserProfileRow(
                                user = detail,
                                isSelf = isSelf,
                                isFollowed = follow.isOn,
                                isFollowing = !controls.canFollow(creator),
                                isBlocked = isBlocked,
                                isBlocking = isBlocking,
                                onToggleFollow = { controls.follow(creator, profile = true) },
                                onFollowPrivately = { controls.follow(creator, privateOnly = true, profile = true) },
                                onToggleBlock = {
                                    if (isBlocked) toggleBlock() else showBlockConfirm = true
                                },
                                onOpenAvatar = onOpenCover,
                            )
                        },
                        details = {
                            UserProfileDetails(
                                user = detail,
                                formatCount = formatCount,
                                onScrollToSection = { sec ->
                                    scope.launch { pagerState.animateScrollToPage(sections.indexOf(sec)) }
                                },
                                onOpenUserBookmarks = onOpenUserBookmarks,
                                onOpenUserFollowing = onOpenUserFollowing,
                            )
                        },
                    ) { tab, manga, active ->
                        val list = tab.list(manga)
                        val empty = when (tab) {
                            UserSection.ILLUST, UserSection.MANGA -> Res.string.user_empty_illust
                            UserSection.NOVEL -> Res.string.user_empty_novel
                            UserSection.SERIES -> if (manga) Res.string.user_empty_manga_series else Res.string.user_empty_series
                            UserSection.RELATED -> Res.string.user_empty_related
                        }
                        key(pages, list) {
                            val frame = observe(pages.state(list))
                            val page = frame.asPage(active)
                            val retry = { pages.retry(list) }
                            val more = { if (active) pages.more(list) }
                            val motion = MaterialTheme.motionScheme
                            PullToRefreshBox(frame.refreshing, retry) {
                                if (list.feed == Feed.USER_WORKS) {
                                    val filter = pages.filters.collectAsState().value
                                    val accepts = remember(filter) { { row: T -> filter?.allows(row.work) == true } }
                                    PagedFeedLayout(
                                        page, stringResource(empty), retry,
                                        loadingContent = { IllustWaterfallSkeleton() },
                                    ) { rows ->
                                        UserGrid(rows, more, accepts) { row, visible ->
                                            cards.Card(row, visible = { visible }, open = open)
                                        }
                                    }
                                } else {
                                    val summaries = if (list == UserList.NOVEL_SERIES) pages.info.collectAsState() else null
                                    PagedUserColumn(page, empty, retry, more, { _, row -> row.work.id }) { row ->
                                        val modifier = animateFeedItem(Modifier, motion)
                                        val info = summaries?.seriesInfo(row.work.id)
                                        cards.Card(
                                            row, modifier, info = info, open = open,
                                            series = { pane.openSeries(it, detailPaneEnabled, navigation) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        detailPane = { if (user != null) detailPane() },
    )

    if (showBlockConfirm) {
        val targetName = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.user_title_default)
        ConfirmDialog(
            title = stringResource(Res.string.user_block_confirm_title, targetName),
            message = stringResource(Res.string.user_block_confirm_message),
            confirmText = stringResource(Res.string.user_block),
            confirmEnabled = !isBlocking && !isBlocked,
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                showBlockConfirm = false
                toggleBlock()
            },
            onDismiss = { showBlockConfirm = false },
        )
    }

    if (showBatchSheet && user != null) {
        UserBatchDownloadLayout(
            user, activeBatch(), excludeAdult, onStart = { options -> startBatch(user, options) },
            onOpenDownloads = navigation::openDownloads, onDismiss = { showBatchSheet = false },
        )
    }
}

@Composable
private fun <T : WorkEntry> UserGrid(
    state: PagedUiState<T>,
    more: () -> Unit,
    visible: ((T) -> Boolean)? = null,
    card: @Composable (T, List<T>) -> Unit,
) {
    SelectableResults(
        state, images = true, books = false, bookmark = true, idOf = { it.work.id },
        selection = null, itemFilter = visible, grid = null, list = null, pinch = true, onLoadMore = more,
    ) { row, items, _, _, _ -> card(row, items) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T : WorkEntry> UserChildPage(
    pages: UserPages<T>,
    list: UserList,
    cards: WorkCards<T, *>,
    allowFavorite: Boolean = true,
    visible: ((T) -> Boolean)? = null,
) {
    val onBack = cards.pages.back
    LaunchedEffect(pages, list) { pages.select(list) }
    val frame by key(pages, list) { pages.state(list).collectAsState() }
    val page = frame.asPage()
    val retry = { pages.retry(list) }
    val more = { pages.more(list) }
    if (list == UserList.BOOKMARK_USERS) {
        CreatorListPage(
            stringResource(Res.string.illust_bookmark_users_title),
            stringResource(Res.string.illust_bookmark_users_empty),
            page, { it.work.id }, onBack, retry, more, fromBookmarks = true,
        ) { cards.Card(it) }
        return
    }
    val works = list == UserList.BOOKMARKS
    val restrict by pages.restrict.collectAsState()
    UserRestrictedLayout(
        if (works) Res.string.user_bookmarks_title else Res.string.user_following_title,
        onBack, pages.request(list).canSelectVisibility, restrict, { pages.restrict(list, it) },
    ) {
        val empty = if (works) Res.string.user_bookmarks_empty else Res.string.user_following_empty
        PullToRefreshBox(frame.refreshing, retry, modifier = Modifier.weight(1f)) {
            PagedFeedLayout(page, stringResource(empty), retry) { rows ->
                if (works) UserGrid(rows, more, visible) { row, items ->
                    cards.Card(row, visible = { items }, allowFavorite = allowFavorite)
                } else CreatorColumn(rows, { it.work.id }, more) { cards.Card(it) }
            }
        }
    }
}
