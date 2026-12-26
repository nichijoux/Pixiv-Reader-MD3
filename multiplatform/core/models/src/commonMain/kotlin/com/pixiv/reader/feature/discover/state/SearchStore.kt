package com.pixiv.reader.feature.discover.state

import kotlinx.coroutines.flow.Flow

data class RecentSearch(val keyword: String, val searchedAt: Long, val id: Long)

interface SearchStore {
    val recentTerms: Flow<List<RecentSearch>>
    val savedConditions: Flow<List<SavedSearch>>
    suspend fun markSearch(word: String)
    suspend fun removeSearch(row: RecentSearch): List<RecentSearch>
    suspend fun clearSearches(): List<RecentSearch>
    suspend fun restoreSearches(rows: List<RecentSearch>)
    suspend fun editSaved(change: (List<SavedSearch>) -> List<SavedSearch>)

    suspend fun setSearchSaved(search: SavedSearch, saved: Boolean, restoring: Boolean = false): Boolean {
        var changed = false
        editSaved { before ->
            val after = before.withSavedSearch(search, saved, restoring)
            changed = after != before
            after
        }
        return changed
    }
}
