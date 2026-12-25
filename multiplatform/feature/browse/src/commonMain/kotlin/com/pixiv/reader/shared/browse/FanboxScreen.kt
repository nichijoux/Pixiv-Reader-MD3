package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.network.fanbox.FANBOX_WEB_URL
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.feature.fanbox.state.FanboxCommentsState
import com.pixiv.reader.feature.fanbox.state.FanboxPlansState
import com.pixiv.reader.feature.fanbox.state.FanboxPostState
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeLayout
import com.pixiv.reader.feature.fanbox.ui.FanboxPostContent
import com.pixiv.reader.feature.fanbox.ui.FanboxPostLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.stringResource

private fun FanboxPostPreview.allowed(prefs: Preferences): Boolean =
    (!prefs.hideAdult || !hasAdultContent) && user?.userId?.toLongOrNull() !in prefs.blockedUsers &&
        tags.orEmpty().none { tag -> prefs.mutedTags.any { it.equals(tag, ignoreCase = true) } }

@Composable
private fun AppUi.fanboxSite(): FanboxSource {
    val session by accounts.state.collectAsState()
    return remember(catalog, session.connectionVersion, session.fanboxVersion) { catalog.fanbox }
}

@Composable
internal fun FanboxScreen(query: Query) {
    val app = LocalApp.current
    val site = app.fanboxSite()
    val prefs by app.library.preferences.collectAsState()
    if (query.id > 0L) {
        FanboxPostPage(query.id.toString(), inline = false, onBack = app.back)
        return
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var items by remember(site) { mutableStateOf(emptyList<FanboxPostPreview>()) }
    var expired by remember(site) { mutableStateOf(false) }
    var loading by remember(site) { mutableStateOf(true) }
    var error by remember(site) { mutableStateOf(false) }
    var cursor by remember(site) { mutableStateOf<String?>(null) }
    var next by remember(site) { mutableStateOf<String?>(null) }
    val seen = remember(site) { mutableSetOf<String>() }
    val creators = siteRequest(site) { site.creators() }
    val rows = items.filter { it.allowed(prefs) }
    val refresh = {
        if (!loading) {
            cursor = null
            revision++
        }
    }
    LaunchedEffect(site, cursor, revision) {
        loading = true
        error = false
        val current = cursor
        try {
            val result = site.posts(current)
            ensureActive()
            expired = result == null
            if (expired || current == null) seen.clear() else seen.add(current)
            if (expired) selected = null
            val previous = if (expired || current == null) emptyList() else items
            items = (previous + result?.items.orEmpty()).distinctBy { it.id }
            next = result?.cursor?.takeIf { it.isNotBlank() && it !in seen }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
            if (items.isNotEmpty() && current == null) app.message(Res.string.desktop_failed)
        } finally {
            loading = false
        }
    }
    val visibleCreators = creators.result.mapContent { users ->
        users.filter { (!prefs.hideAdult || !it.hasAdultContent) && it.user?.userId?.toLongOrNull() !in prefs.blockedUsers }
    }
    FanboxHomeLayout(
        onBack = app.back,
        onOpenPost = { id ->
            id.toLongOrNull()?.let { app.navigate(Destination.Listing(Query(Feed.FANBOX, id = it))) }
        },
        onOpenWeb = { url, _ -> app.runTask { app.actions.openLink(url) } },
        postsState = PagedUiState(rows, loading && items.isEmpty(), loading && cursor != null, next != null,
            if (error) stringResource(Res.string.load_more_failed_retry) else null),
        postsRefreshing = loading && cursor == null && items.isNotEmpty(),
        creators = visibleCreators, creatorsRefreshing = creators.refreshing, sessionExpired = expired,
        selectedPostId = selected, onSelect = { selected = it }, refreshPosts = refresh,
        retry = refresh,
        loadMorePosts = {
            if (!loading && next != null) {
                if (cursor == next) revision++ else cursor = next
            }
        },
        loadCreators = { creators.reload() },
        login = { app.runTask { app.actions.openLink("${FANBOX_WEB_URL}login") } },
        formatMetric = app.actions::count,
    ) {
        selected?.let { id -> key(id) { FanboxPostPage(id, inline = true, onBack = { selected = null }) } }
    }
}

@Composable
internal fun FanboxPostPage(id: String, inline: Boolean, onBack: () -> Unit) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val site = app.fanboxSite()
    val record = siteRequest(site, id) { site.article(id) }
    val article = (record.result as? LoadState.Content)?.data
    val post = article?.post
    val permitted = post == null || post.allowed(prefs)
    val creator = post?.creatorId
    val plans = siteRequest(site, creator, enabled = permitted && post?.isRestricted == true && !creator.isNullOrBlank()) {
        site.plans(requireNotNull(creator))
    }
    val comments = siteRequest(site, id, enabled = permitted) { site.replies(id) }
    val title = if (permitted) post?.title.orEmpty().ifEmpty { stringResource(Res.string.fanbox_post_title) }
        else stringResource(Res.string.fanbox_post_title)
    val url = "${FANBOX_WEB_URL}posts/$id"
    val open: (String, String) -> Unit = { link, _ -> app.runTask { app.actions.openLink(link) } }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        if (!permitted) Feedback(Res.string.content_filtered_empty)
        else FanboxPostContent(
            postState = when (val state = record.result) {
                LoadState.Loading -> FanboxPostState.Loading
                is LoadState.Content -> FanboxPostState.Loaded(state.data.post, state.data.sections, state.data.bodyFallback)
                is LoadState.Error -> FanboxPostState.Error()
            },
            plansState = when (val state = plans.result) {
                LoadState.Loading -> FanboxPlansState.Loading
                is LoadState.Content -> FanboxPlansState.Loaded(state.data)
                is LoadState.Error -> FanboxPlansState.Error()
            },
            commentsState = when (val state = comments.result) {
                LoadState.Loading -> FanboxCommentsState.Loading
                is LoadState.Content -> state.data?.let { FanboxCommentsState.Loaded(it) } ?: FanboxCommentsState.Locked
                is LoadState.Error -> FanboxCommentsState.Error()
            },
            postUrl = url,
            onRetry = { record.reload(); comments.reload() },
            onRetryPlans = plans::reload,
            onRetryComments = comments::reload,
            onOpenWeb = open,
            onOpenImage = { image, name ->
                val author = Creator(post?.user?.userId?.toLongOrNull() ?: 0L, post?.user?.name.orEmpty())
                app.navigate(Destination.Viewer(Work(id.toLongOrNull() ?: 0L, Kind.ARTICLE, name, author,
                    cover = image, adult = post?.hasAdultContent == true)))
            },
            openLink = { open(it, title) },
            formatBytes = app.actions::fileSize,
            modifier = modifier,
        )
    }
    if (inline) content(Modifier) else FanboxPostLayout(
        title, url, onBack, open, postLoaded = permitted && post != null, content = content,
    )
}
