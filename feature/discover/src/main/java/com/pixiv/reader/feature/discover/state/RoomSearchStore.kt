package com.pixiv.reader.feature.discover.state

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class RoomSearchStore @Inject constructor(
    private val history: SearchHistoryDao,
    private val preferences: UserPreferences,
) : SearchStore {
    private val gson = Gson()
    private val savedType = object : TypeToken<List<SavedSearch>>() {}.type

    override val recentTerms = history.observeRecent(20).map { rows -> rows.map { it.term() } }
    override val savedConditions = preferences.savedSearches.distinctUntilChanged().map { decodeSearchHistory(it, gson) }

    override suspend fun markSearch(word: String) = history.replaceTop(SearchHistoryEntity(keyword = word))

    override suspend fun removeSearch(row: RecentSearch): List<RecentSearch> =
        if (history.delete(row.id, row.keyword, row.searchedAt) > 0) listOf(row) else emptyList()

    override suspend fun clearSearches() = history.takeAll().map { it.term() }

    override suspend fun restoreSearches(rows: List<RecentSearch>) = history.restoreRemoved(rows.map { it.entity() })

    override suspend fun editSaved(change: (List<SavedSearch>) -> List<SavedSearch>) {
        preferences.updateSavedSearches { raw ->
            val before = decodeSearchHistory(raw, gson)
            val after = change(before)
            if (after == before) raw else gson.toJson(after, savedType)
        }
    }

    private fun SearchHistoryEntity.term() = RecentSearch(keyword, searchedAt, id)
    private fun RecentSearch.entity() = SearchHistoryEntity(id, keyword, searchedAt)
}
