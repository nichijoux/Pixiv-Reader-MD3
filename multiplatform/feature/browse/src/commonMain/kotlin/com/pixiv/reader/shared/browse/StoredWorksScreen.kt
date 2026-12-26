package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.user.state.StoredItems
import com.pixiv.reader.core.common.model.selectState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.feature.user.ui.StoredWorkLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun StoredWorksScreen(state: BrowseState) {
    val app = LocalApp.current
    val edits = app.rememberLibraryEdits()
    val later = state.initial.feed == Feed.LATER
    val prefs by app.library.preferences.collectAsState()
    val rules = remember(prefs, state) { prefs.feedFilter(state.initial) }
    val scope = rememberCoroutineScope()
    fun query(type: String) = state.initial.copy(contentType = type)
    val items = remember(state, app, app.catalog, rules, edits) {
        StoredItems(
            scope, later, app.localActions, edits, Work::id,
            observe = { type ->
                val q = query(type)
                state.results(q).controllerFor(app, q, rules).pages.state.selectState { it.items }
            },
            take = { type -> app.library.clearStored(query(type)) },
        )
    }
    var opened by remember(state) { mutableStateOf<Work?>(null, referentialEqualityPolicy()) }
    StoredWorkLayout(
        items = items,
        pane = state.pane,
        // 从详情继续浏览的相邻作品可能不在本地列表中，只监听由列表打开的那一项。
        selectedId = { work -> work.id.takeIf { work === opened } },
        onBack = app.back,
        detail = { WorkDetail(it, state.pane::close, state.pane::replace) },
        initialType = state.query.contentType,
        onSelect = { state.choose(query(it.targetType)) },
    ) { tab, _, pane ->
        val q = query(tab.targetType)
        FeedList(q, state.results(q), state.selection, { work ->
            opened = work
            state.pane.open(work, pane && (work.isImage || work.isNovel)) {
                app.navigate(Destination.Detail(it))
            }
        }, Modifier.fillMaxSize(), empty = tab.empty(later))
    }
}
