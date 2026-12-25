package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.fanbox.FANBOX_WEB_URL
import com.pixiv.reader.core.network.fanbox.FanboxHome
import com.pixiv.reader.core.network.fanbox.acceptsFanboxPost
import com.pixiv.reader.core.network.fanbox.fanboxRules
import com.pixiv.reader.feature.fanbox.state.FanboxCommentsState
import com.pixiv.reader.feature.fanbox.state.FanboxPlansState
import com.pixiv.reader.feature.fanbox.state.FanboxPostState
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeLayout
import com.pixiv.reader.feature.fanbox.ui.FanboxPostContent
import com.pixiv.reader.feature.fanbox.ui.FanboxPostLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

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
    val rules = prefs.feedFilter(query).fanboxRules()
    key(site, rules) {
        val scope = rememberCoroutineScope()
        val home = remember {
            FanboxHome(scope, site::posts, site::creators) { app.message(Res.string.core_msg_refresh_failed) }
        }
        LaunchedEffect(home) { home.bind(rules) }
        val posts by home.posts.collectAsState()
        val creators by home.creators.result.collectAsState()
        val refreshing by home.creators.refreshing.collectAsState()
        var selection by rememberSaveable { mutableStateOf<String?>(null) }
        val selected = posts.visiblePostId(selection)
        LaunchedEffect(posts, selection) {
            if (!posts.loading && selected == null) selection = null
        }
        FanboxHomeLayout(
            onBack = app.back,
            onOpenPost = { id ->
                id.toLongOrNull()?.let { app.navigate(Destination.Listing(Query(Feed.FANBOX, id = it))) }
            },
            onOpenWeb = { url, _ -> app.runTask { app.actions.openLink(url) } },
            postsState = posts, creators = creators, creatorsRefreshing = refreshing,
            selectedPostId = selected, onSelect = { selection = it },
            refreshPosts = home::refreshPosts, retry = home::retry,
            loadMorePosts = home::loadMorePosts, loadCreators = home::loadCreators,
            login = { app.runTask { app.actions.openLink("${FANBOX_WEB_URL}login") } },
            formatMetric = app.actions::count,
        ) {
            selected?.let { id -> key(id) { FanboxPostPage(id, inline = true, onBack = { selection = null }) } }
        }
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
    val permitted = post == null || prefs.feedFilter(Query(Feed.FANBOX)).acceptsFanboxPost(post)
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
