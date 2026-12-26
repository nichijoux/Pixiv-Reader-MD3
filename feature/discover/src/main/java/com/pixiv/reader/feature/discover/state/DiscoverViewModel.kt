package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.shared.Trend
import com.pixiv.reader.core.common.model.TrendingTags
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.LocalActions
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    searchStore: RoomSearchStore,
    localActions: LocalActions,
    private val userPreferences: UserPreferences,
    favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    val batch = WorkBatch(viewModelScope, favoriteActions::interactionVersion)
    val trends = TrendingTags<Trend>()
    val records = SearchRecords(viewModelScope, searchStore, localActions, libraryEdits)
    val session = pixivRepository.catalog.searchSession(
        launch = { task -> viewModelScope.launch { task() } },
        premium = pixivRepository.pixivApi.session.isPremium,
        dateRange = { durationRange(it) },
        parseLink = PixivUrlParser::parse,
        record = records::record,
        persist = { filters -> libraryEdits.launch { userPreferences.saveSearchFilters(filters) } },
    )

    init {
        trends.load(viewModelScope) {
            val cached = optional { userPreferences.cachedHotTags() }.orEmpty()
            val terms = cached.ifEmpty {
                val names = pixivRepository.catalog.trending().map { it.label }.filter(String::isNotBlank)
                viewModelScope.launch { optional { userPreferences.setHotTags(names) } }
                names
            }
            terms.map { Trend(it, it) }
        }
        viewModelScope.launch {
            session.restore(optional { userPreferences.searchFilters() } ?: SearchFilters())
        }
    }

    fun downloadSelectedIllusts(selectedIds: Set<Long>) {
        val items = session.items(SearchType.ILLUST).mapNotNull(UserEntry::image)
        viewModelScope.launch { illustDownloadEnqueuer.enqueueSelection(items, selectedIds)?.let { sendMessage(it) } }
    }

    suspend fun reportBatch(result: BatchResult<Long>) {
        if (result.succeeded.isNotEmpty()) {
            sendMessage(UiMessage(R.string.search_batch_bookmarked, listOf(result.succeeded.size), MessageType.SUCCESS))
        }
        if (result.failed.isNotEmpty()) sendMessage(UiMessage(R.string.search_batch_bookmark_failed, type = MessageType.ERROR))
    }
}
