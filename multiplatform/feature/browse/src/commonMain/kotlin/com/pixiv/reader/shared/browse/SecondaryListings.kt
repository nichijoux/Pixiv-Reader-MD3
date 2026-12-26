package com.pixiv.reader.shared.browse

import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.stringResource
import com.pixiv.reader.core.ui.component.list.feedPage
import com.pixiv.reader.core.common.model.userRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.feature.discover.ui.PixivisionLayout
import com.pixiv.reader.feature.user.ui.UserChildPage
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*

@Composable
internal fun ArticleScreen(state: BrowseState) {
    val app = LocalApp.current
    val results = state.results(state.query)
    val channel = remember(results, app.catalog) {
        results.articles?.takeIf { it.first === app.catalog }?.second
            ?: app.catalog.articleChannel().also { results.articles = app.catalog to it }
    }
    val page = channel.feedPage(errorLabel = stringResource(Res.string.load_more_failed_retry))
    PixivisionLayout(
        onBack = app.back,
        page = page.state,
        onRetry = page.retry,
        onLoadMore = page.more,
        onOpen = { url -> app.runTask(Res.string.pixivision_open_failed) { app.actions.openLink(url) } },
    )
}

@Composable
internal fun UserListing(state: BrowseState) {
    val app = LocalApp.current
    val q = state.query
    val pages = rememberUserPages(q.id, q.privateOnly)
    val prefs by app.library.preferences.collectAsState()
    val list = requireNotNull(q.userRequest(app.accounts.state.value.active?.uid ?: 0L)).list
    UserChildPage(pages, list, app.back) { row, _ ->
        FeedCard(row, prefs, false, null, app::openWork)
    }
}
