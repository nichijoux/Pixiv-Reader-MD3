package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.network.search.searchEntries
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.LocalActions
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.search.suggestTagNames
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    searchStore: RoomSearchStore,
    localActions: LocalActions,
    private val userPreferences: UserPreferences,
    val favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    companion object {
        private const val HOT_TAGS_TTL_MS = 24L * 60 * 60 * 1000
    }

    val batch = WorkBatch(viewModelScope, favoriteActions::interactionVersion)
    private val _hotTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val hotTags: StateFlow<List<TrendingTag>> = _hotTags.asStateFlow()

    val records = SearchRecords(viewModelScope, searchStore, localActions, libraryEdits)
    private val choices = MutableStateFlow(SearchOptions())
    val options = choices.asStateFlow()

    val session = SearchSession(
        launch = { task -> viewModelScope.launch { task() } },
        premium = pixivRepository.pixivApi.session.isPremium,
        dateRange = { durationRange(it) },
        source = { plan ->
            val query = plan.resultsQuery()
            PagedState<UserEntry>(keySelector = { it.work.id }).searchPage(plan) { cursor ->
                pixivRepository.request { searchEntries(query, cursor, ::UserEntry) }
            }
        },
        isLink = { PixivUrlParser.parse(it) != null },
        suggest = { pixivRepository.request { suggestTagNames(it) } },
        record = records::record,
        persist = { filters -> libraryEdits.launch { userPreferences.saveSearchFilters(filters) } },
    )

    init {
        loadHotTags()
        loadOptions()
        viewModelScope.launch {
            val filters = try {
                userPreferences.searchFilters()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SearchFilters()
            }
            session.restore(filters)
        }
    }

    private fun loadOptions() {
        viewModelScope.launch {
            runCatching { pixivRepository.request { searchChoices() } }.onSuccess { choices.value = it }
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

    private fun loadHotTags() {
        viewModelScope.launch {
            val cached = runCatching { userPreferences.hotTags.first() }.getOrDefault(emptyList())
            val cachedAt = runCatching { userPreferences.hotTagsUpdatedAt.first() }.getOrDefault(0L)
            if (cached.isNotEmpty() && System.currentTimeMillis() - cachedAt < HOT_TAGS_TTL_MS) {
                _hotTags.value = cached.map { TrendingTag(tag = it) }
                return@launch
            }
            runCatching { pixivRepository.request { homeTags() } }
                .onSuccess { tags ->
                    val names = tags
                        .map { it.translated_name ?: it.tag ?: "" }
                        .filter { it.isNotBlank() }
                    _hotTags.value = names.map { TrendingTag(tag = it) }
                    if (names.isNotEmpty()) {
                        viewModelScope.launch {
                            runCatching {
                                userPreferences.setHotTags(names)
                                userPreferences.setHotTagsUpdatedAt(System.currentTimeMillis())
                            }
                        }
                    }
                }
        }
    }
}
