package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.model.ReadingSource
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.shared.ReadingStore
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class ReadingShelf(
    scope: CoroutineScope,
    private val store: ReadingStore,
    private val actions: LocalActions,
    private val edits: LibraryEdits,
    blocked: Flow<Set<String>>,
    localOnly: Boolean = false,
) {
    val entries = store.recentBooks.combine(blocked) { rows, hidden ->
        rows.filter { row ->
            val source = ReadingSource.from(row.sourceKey)
            source != ReadingSource.IMAGE && (!localOnly || source == ReadingSource.LOCAL) &&
                "novel:${row.novelId}" !in hidden
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun remove(entry: ReadingPlace) = edits.remove(Res.string.novel_continue_reading_removed) {
        actions.change("reading:${entry.novelId}:${entry.sourceKey}") {
            store.removePosition(entry.novelId, entry.sourceKey)
        }
    }

    fun clearOnline() = edits.remove(Res.string.novel_continue_reading_cleared) {
        actions.change("reading:online", store::clearOnlinePositions)
    }
}
