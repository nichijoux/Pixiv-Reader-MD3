package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.searchTerm
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.interaction.removal
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class SearchRecords(
    scope: CoroutineScope,
    private val store: SearchStore,
    private val actions: LocalActions,
    private val edits: LibraryEdits,
) {
    val recent = store.recentTerms.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val saved = store.savedConditions.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun record(input: String) {
        val word = searchTerm(input) ?: return
        edits.launch {
            actions.change("search:$word") {
                store.markSearch(word)
                null
            }
        }
    }

    fun setSaved(search: SavedSearch, enabled: Boolean) =
        edits.remove(Res.string.search_saved_removed_msg, { listOf(search.keyword) }) {
            actions.change(search) {
                if (!store.setSearchSaved(search, enabled) || enabled) null
                else LocalResult { store.setSearchSaved(search, true, restoring = true) }
            }
        }

    fun remove(row: RecentSearch? = null) {
        val message = if (row == null) Res.string.search_history_cleared_msg else Res.string.search_history_deleted_msg
        edits.remove(message, { count -> listOf(row?.keyword ?: count) }) {
            actions.change(if (row == null) "searches" else "search:${row.keyword}") {
                val snapshot = if (row == null) store.clearSearches() else store.removeSearch(row)
                snapshot.removal(store::restoreSearches)
            }
        }
    }
}
