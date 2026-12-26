package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.feature.fanbox.ui.FanboxArticlePage
import com.pixiv.reader.feature.fanbox.state.FanboxSession
import androidx.compose.runtime.*
import com.pixiv.reader.core.network.fanbox.fanboxRules
import com.pixiv.reader.feature.fanbox.ui.FanboxHomeLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun FanboxScreen(query: Query, close: (() -> Unit)? = null) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val rules = prefs.feedFilter(query).fanboxRules()
    val id = query.id.takeIf { it > 0 }?.toString()
    val site = remember(app.catalog, account.connectionVersion, account.fanboxVersion) { app.catalog.fanbox }
    val open: (String) -> Unit = { url -> app.runTask { app.actions.openLink(url) } }
    val web: (String, String) -> Unit = { link, _ -> open(link) }
    val image: (FanboxPostPreview, String, String) -> Unit = { post, url, name ->
        val creator = Creator(post.user?.userId?.toLongOrNull() ?: 0L, post.user?.name.orEmpty())
        app.navigate(Destination.Viewer(Work(
            post.id.toLongOrNull() ?: 0L, Kind.FANBOX, name, creator,
            cover = url, adult = post.hasAdultContent, tags = post.tags.orEmpty(),
        )))
    }
    key(site, id, account.generation, account.fanboxVersion) {
        val scope = rememberCoroutineScope()
        val session = remember {
            FanboxSession(scope, site, id, account.fanboxVersion) { app.message(Res.string.core_msg_refresh_failed) }
        }
        LaunchedEffect(rules) { session.bind(rules) }
        if (id != null) {
            FanboxArticlePage(id, session.article, close ?: app.back, web, image, open, app.actions::fileSize)
        } else {
            FanboxHomeLayout(
                session, app.back,
                onOpenPost = { value ->
                    value.toLongOrNull()?.let { app.navigate(Destination.Listing(Query(Feed.FANBOX, id = it))) }
                },
                onOpenWeb = web, onOpenImage = image, onExternal = open,
                formatBytes = app.actions::fileSize, formatMetric = app.actions::count,
            )
        }
    }
}
