package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.FilterTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.feature.user.state.UserSection
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun UserScreen(work: Work, failed: Boolean, retry: () -> Unit, close: () -> Unit) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val id = work.id
    val user = work.authorInfo?.takeIf { it.id == id && !failed && !work.muted }
    val self = id == session.active?.uid
    val localBlocked = id in prefs.blockedUsers
    val title = user?.name ?: stringResource(Res.string.user_title_default)
    val state = remember(id) { BrowseState(Query(Feed.USER_WORKS, id = id)) }
    val history = remember(id) { mutableStateListOf<Work>() }
    val selected = history.lastOrNull()?.takeIf { user != null }
    val dismiss = { history.clear() }
    val pop: () -> Unit = { if (history.isNotEmpty()) history.removeAt(history.lastIndex) }
    val push: (Work) -> Unit = { if (it.key != history.lastOrNull()?.key) history.add(it) }
    var showBatch by rememberSaveable(id) { mutableStateOf(false) }
    var confirmBlock by rememberSaveable(id) { mutableStateOf(false) }
    val blocks by app.remoteBlocks.states.collectAsState()
    var available by remember(id, session.webVersion, session.connectionVersion) { mutableStateOf(false) }
    val remoteBlock = blocks[id]?.isOn.takeIf { available }
    val blocking = blocks[id]?.inFlight == true
    LaunchedEffect(id, self, user != null, app.catalog, session.webVersion, session.connectionVersion) {
        if (user == null) {
            available = false
            dismiss()
            return@LaunchedEffect
        }
        if (!self) available = try {
            app.remoteBlocks.load(id) { app.catalog.isUserBlocked(id) } != null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    fun toggleBlock() {
        val next = !(remoteBlock ?: return)
        if (blocking) return
        app.runTask(Res.string.user_block_failed) {
            app.remoteBlocks.change(id, next) { app.catalog.changeUserBlock(id, next) }.getOrThrow()
        }
    }
    val pager = rememberPagerState(pageCount = { UserSection.entries.size })
    val scope = rememberCoroutineScope()
    val confirmedZeroWorks = user?.hasNoWorks == true
    val openBatch = { showBatch = true }
    val openBookmarks = { app.navigate(Destination.Listing(Query(Feed.BOOKMARKS, id = id))) }
    val openFollowing = { app.navigate(Destination.Listing(Query(Feed.FOLLOWING_USERS, id = id))) }
    val actions = userDetailActions(
        detailOpen = selected != null,
        confirmedZeroWorks = confirmedZeroWorks,
        onOpenBookmarks = openBookmarks,
        onOpenFollowing = openFollowing,
        onDownload = openBatch,
    )
    Scaffold(
        topBar = {
            UserPageTopBar(
                title = title,
                onBack = detailPaneBackAction(selected, close),
                hasUser = user != null,
                isSelf = self,
                isLocalBlocked = localBlocked,
                confirmedZeroWorks = confirmedZeroWorks,
                onToggleLocalBlock = {
                    app.runTask {
                        app.localActions.filter(FilterTarget.Author(id, work.creator.name), !localBlocked)
                    }
                },
                onDownload = openBatch.takeIf { actions.isEmpty() },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        ListDetailOverlay(
            selected = selected,
            onClose = dismiss,
            onBack = pop,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            listContent = { width, pane ->
                AdaptiveContentBox(maxWidth = width) {
                    when {
                        user == null && failed -> Feedback(Res.string.detail_load_retry, retry = retry)
                        user == null -> UserProfileSkeleton()
                        else -> UserSectionLayout(
                            pagerState = pager,
                            actions = actions,
                            onSelect = { tab, manga -> state.choose(tab.query(id, manga)) },
                            profile = {
                                UserProfileRow(
                                    user = user, isSelf = self, isFollowed = work.creator.followed,
                                    isFollowing = app.busy("follow:$id"),
                                    isBlocked = remoteBlock == true, isBlocking = remoteBlock == null || blocking,
                                    onToggleFollow = { app.follow(work.creator) },
                                    onFollowPrivately = { app.follow(work.creator, privateOnly = true) },
                                    onToggleBlock = { if (remoteBlock == true) toggleBlock() else confirmBlock = true },
                                    onOpenAvatar = { app.navigate(Destination.Viewer(work.copy(cover = it))) },
                                )
                            },
                            details = {
                                UserProfileDetails(
                                    user = user, formatCount = { app.actions.count(it.toInt()) },
                                    onScrollToSection = { scope.launch { pager.animateScrollToPage(it.ordinal) } },
                                    onOpenUserBookmarks = openBookmarks,
                                    onOpenUserFollowing = openFollowing,
                                )
                            },
                        ) { section, manga, active ->
                            UserWorks(state, section, id, manga, active, selected) { item ->
                                when {
                                    item.kind == Kind.USER -> app.navigate(Destination.Detail(item))
                                    item.kind == Kind.SERIES && !item.novelSeries ->
                                        app.navigate(Destination.Listing(Query(Feed.MANGA_SERIES, id = item.id)))
                                    pane -> {
                                        history.clear()
                                        history.add(item)
                                    }
                                    item.kind == Kind.SERIES -> app.navigate(Destination.Listing(Query(Feed.SERIES, id = item.id)))
                                    else -> app.navigate(Destination.Detail(item))
                                }
                            }
                        }
                    }
                }
            },
            detailPane = {
                if (selected != null) key(selected.key) {
                    if (selected.kind == Kind.SERIES) {
                        NovelSeriesScreen(remember { BrowseState(Query(Feed.SERIES, id = selected.id)) }, push)
                    } else {
                        WorkDetail(selected, close = pop, onRelated = push, onSeries = push)
                    }
                }
            },
        )
    }
    if (confirmBlock) ConfirmDialog(
        title = stringResource(Res.string.user_block_confirm_title, title),
        message = stringResource(Res.string.user_block_confirm_message),
        confirmText = stringResource(Res.string.user_block),
        confirmEnabled = !blocking && remoteBlock == false,
        variant = ConfirmDialogVariant.DANGER,
        onConfirm = { confirmBlock = false; toggleBlock() },
        onDismiss = { confirmBlock = false },
    )
    if (showBatch && user != null) {
        val batches by app.downloads.batches.collectAsState()
        UserBatchDownloadLayout(
            user = user,
            activeBatch = batches.any { it.targetUserId == id && it.isActive },
            defaultExcludeR18 = prefs.hideAdult,
            defaultLimit = 20,
            onStart = { options ->
                showBatch = false
                app.runTask { app.downloads.startBatch(user, options) }
            },
            onOpenDownloads = { app.navigate(Destination.Downloads) },
            onDismiss = { showBatch = false },
        )
    }
}

private fun UserSection.query(id: Long, manga: Boolean) = when (this) {
    UserSection.ILLUST -> Query(Feed.USER_WORKS, id = id, contentType = "illust")
    UserSection.MANGA -> Query(Feed.USER_WORKS, id = id, contentType = "manga")
    UserSection.NOVEL -> Query(Feed.USER_NOVELS, id = id)
    UserSection.SERIES -> Query(if (manga) Feed.USER_MANGA_SERIES else Feed.USER_NOVEL_SERIES, id = id)
    UserSection.RELATED -> Query(Feed.RELATED_USERS, id = id)
}

@Composable
private fun UserWorks(
    state: BrowseState, tab: UserSection, id: Long, manga: Boolean, active: Boolean, selected: Work?, open: (Work) -> Unit,
) {
    val query = tab.query(id, manga)
    val empty = when (tab) {
        UserSection.ILLUST, UserSection.MANGA -> Res.string.user_empty_illust
        UserSection.NOVEL -> Res.string.user_empty_novel
        UserSection.SERIES -> if (manga) Res.string.user_empty_manga_series else Res.string.user_empty_series
        UserSection.RELATED -> Res.string.user_empty_related
    }
    key(query) {
        FeedList(query, state.results(query), selected, open, Modifier.fillMaxSize(), empty = empty, currentPage = active)
    }
}
