package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.pixiv.reader.core.network.fanbox.FANBOX_WEB_URL
import com.pixiv.reader.core.network.fanbox.FanboxHome
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.fanbox.fanboxRules
import com.pixiv.reader.feature.fanbox.state.FanboxPostController
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeLayout
import com.pixiv.reader.feature.fanbox.ui.FanboxPostLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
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
    val rules = prefs.feedFilter(Query(Feed.FANBOX)).fanboxRules()
    key(site, id, rules) {
        val scope = rememberCoroutineScope()
        val controller = remember { FanboxPostController(scope, site) }
        val state by controller.state.collectAsState()
        LaunchedEffect(controller) { controller.select(id, rules) }
        val open: (String, String) -> Unit = { link, _ -> app.runTask { app.actions.openLink(link) } }
        FanboxPostLayout(
            id = id, state = state, controller = controller, onBack = onBack.takeUnless { inline },
            onOpenWeb = open, openLink = open,
            onOpenImage = { image, name ->
                val post = state.post.postOrNull
                val author = Creator(post?.user?.userId?.toLongOrNull() ?: 0L, post?.user?.name.orEmpty())
                app.navigate(Destination.Viewer(Work(id.toLongOrNull() ?: 0L, Kind.FANBOX, name, author,
                    cover = image, adult = post?.hasAdultContent == true, tags = post?.tags.orEmpty())))
            },
            formatBytes = app.actions::fileSize,
        )
    }
}
