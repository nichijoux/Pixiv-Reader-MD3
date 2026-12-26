package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.list.feedPage
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun catalogPage(query: Query, results: Results, current: Boolean = true): FeedPage<Work> {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val controller = rememberFeedController(query, prefs, results)
    val stored = query.page() == BrowsePage.STORED
    val revision = if (stored) app.library.changed.collectAsState().value else 0L
    return controller.feedPage(current = current, errorLabel = stringResource(Res.string.load_more_failed_retry),
        revision = results.refresh to revision) {
        val reload = results.refresh != results.applied || stored && results.localRevision != revision
        results.localRevision = revision
        results.applied = results.refresh
        reload
    }
}
