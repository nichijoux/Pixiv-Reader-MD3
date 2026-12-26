package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.LocalActions
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.search.fetchIllustPage
import com.pixiv.reader.core.network.search.fetchNovelPage
import com.pixiv.reader.core.network.search.fetchUserPage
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
    private val favoriteActions: FavoriteActions,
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

    // 跨页重复 ID 会导致列表 key 冲突；用户预览缺失 user 时返回 null 避免误去重
    val illustPaged = PagedState<Illust>(keySelector = { it.id })
    val novelPaged = PagedState<Novel>(keySelector = { it.id })
    val userPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    val session = SearchSession(
        launch = { task -> viewModelScope.launch { task() } },
        premium = pixivRepository.pixivApi.session.isPremium,
        dateRange = { durationRange(it) },
        source = { plan ->
            val request = plan.toRequest()
            when (plan.type) {
                SearchType.ILLUST -> illustPaged.searchPage(plan) { pixivRepository.request { fetchIllustPage(request, it) } }
                SearchType.NOVEL -> novelPaged.searchPage(plan) { pixivRepository.request { fetchNovelPage(request, it) } }
                SearchType.USER -> userPaged.searchPage(plan) { pixivRepository.request { fetchUserPage(plan.rawWord, it) } }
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

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun downloadSelectedIllusts(selectedIds: Set<Long>) {
        val items = illustPaged.items.value
        viewModelScope.launch { illustDownloadEnqueuer.enqueueSelection(items, selectedIds)?.let { sendMessage(it) } }
    }

    fun batchBookmarkSelected(type: SearchType, selectedIds: Set<Long>, onRemaining: (Set<Long>) -> Unit) {
        if (type == SearchType.USER) return
        val novel = type == SearchType.NOVEL
        val initial = if (novel) novelPaged.items.value.associate { it.id to it.is_bookmarked }
        else illustPaged.items.value.associate { it.id to it.is_bookmarked }
        favoriteActions.submitBatch(
            batch, novel, BatchOperation.ADD, selectedIds, initial = initial, onRemaining = onRemaining,
        ) { result ->
            if (result.succeeded.isNotEmpty()) {
                sendMessage(UiMessage(R.string.search_batch_bookmarked, listOf(result.succeeded.size), MessageType.SUCCESS))
            }
            if (result.failed.isNotEmpty()) sendMessage(UiMessage(R.string.search_batch_bookmark_failed, type = MessageType.ERROR))
        }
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
