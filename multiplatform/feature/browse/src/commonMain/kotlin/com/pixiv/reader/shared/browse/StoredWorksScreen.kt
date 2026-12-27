package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.feature.user.state.StoredItems
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.common.model.selectState
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.StoredWorkLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import kotlinx.coroutines.flow.first

@Composable
internal fun StoredWorksScreen(state: BrowseState) {
    val app = LocalApp.current
    val edits = app.rememberLibraryEdits()
    val later = state.initial.feed == Feed.LATER

    val rules = state.initial.channelRules(LocalFeedFilter.current)
    val scope = rememberCoroutineScope()
    fun query(type: String) = state.initial.copy(contentType = type)
    val items = remember(state, app, app.catalog, rules, edits) {
        StoredItems<Work>(
            scope, later, app.localActions, edits,
            observe = { type ->
                val q = query(type)
                state.results(q).controllerFor(app, q, rules).pages.state.selectState { it.items }
            },
            take = { type -> app.library.clearStored(query(type)) },
            // 分页窗口可能只剩首屏，只有确认本地记录已删除才关闭右栏。
            awaitStoredRemoval = { type, id ->
                val q = query(type)
                app.library.storedChanges(q).first { optional { app.library.containsStored(q, id) } == false }
            },
        )
    }
    var opened by remember(state) { mutableStateOf<Work?>(null, referentialEqualityPolicy()) }
    StoredWorkLayout(
        items = items,
        pane = state.pane,
        // 从详情继续浏览的相邻作品可能不在本地列表中，只监听由列表打开的那一项。
        selectedId = { work -> work.id.takeIf { work === opened } },
        detail = { WorkDetail(it, state.pane::close, state.pane::replace, listing = state) },
        initialType = state.query.contentType,
        onSelect = { state.choose(query(it.targetType)) },
        cards = desktopCards(),
        bookmarkUnknown = { app.bookmarkStored(it, app.library.preferences.value.privateFavorites) },
        onPreview = { opened = it },
        feed = { tab, _, _ ->
            val q = query(tab.targetType)
            catalogPage(q, state.results(q))
        },
        grid = { state.results(query(it.targetType)).grid },
        list = { state.results(query(it.targetType)).list },
        refresh = { state.results(query(it.targetType)).refresh++ },
    )
}
