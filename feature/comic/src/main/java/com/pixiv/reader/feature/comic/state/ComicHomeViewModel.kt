package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.ComicBanner
import com.pixiv.api.model.ComicWorkSummary
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.network.comic.ComicRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.comic.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ComicRankingMode {
    WEEKLY,

    POPULARITY,
}

data class ComicTopData(
    val banners: List<ComicBanner> = emptyList(),
    val recentWorks: List<ComicWorkSummary> = emptyList(),
)

typealias ComicTopState = LoadState<ComicTopData>

/** 标签 + 当前模式/标签下的榜单（服务端整榜下发，无翻页游标）。 */
data class ComicRankingState(
    val labels: List<String> = emptyList(),
    val selectedMode: ComicRankingMode = ComicRankingMode.WEEKLY,
    val selectedLabel: String? = null,
    val loadState: LoadState<List<ComicWorkSummary>> = LoadState.Loading,
)

@HiltViewModel
class ComicHomeViewModel @Inject constructor(
    private val comicRepository: ComicRepository,
) : MessageViewModel() {

    private val _top = MutableStateFlow<ComicTopState>(LoadState.Loading)
    val top: StateFlow<ComicTopState> = _top.asStateFlow()

    private val _topRefreshing = MutableStateFlow(false)
    val topRefreshing: StateFlow<Boolean> = _topRefreshing.asStateFlow()

    private val _ranking = MutableStateFlow(ComicRankingState())
    val ranking: StateFlow<ComicRankingState> = _ranking.asStateFlow()

    private val _rankingRefreshing = MutableStateFlow(false)
    val rankingRefreshing: StateFlow<Boolean> = _rankingRefreshing.asStateFlow()

    private var topJob: Job? = null
    private var rankingJob: Job? = null

    init {
        loadTop()
        loadLabels()
    }

    fun loadTop(isRefresh: Boolean = false) {
        if (topJob?.isActive == true) return
        val hasContent = _top.value is LoadState.Content
        if (isRefresh && hasContent) {
            _topRefreshing.value = true
        } else {
            _top.value = LoadState.Loading
        }
        topJob = viewModelScope.launch {
            try {
                val data = comicRepository.api.top().data
                _top.value = LoadState.Content(
                    ComicTopData(
                        banners = data?.banners.orEmpty(),
                        recentWorks = data?.recentUpdatedOfficialWorks.orEmpty(),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!hasContent) _top.value = LoadState.Error(e.message)
                notifyFailure(e)
            } finally {
                _topRefreshing.value = false
            }
        }
    }

    private fun loadLabels() {
        // 标签请求与榜单请求共用 rankingJob，避免并发覆盖。
        if (rankingJob?.isActive == true) return
        _ranking.value = _ranking.value.copy(loadState = LoadState.Loading)
        rankingJob = viewModelScope.launch {
            try {
                // 两个榜单共用同一组标签，只拉周榜的。
                val labels = comicRepository.api.weeklyRankingLabels().data?.labels.orEmpty()
                _ranking.value = _ranking.value.copy(
                    labels = labels,
                    selectedLabel = labels.firstOrNull(),
                    loadState = if (labels.isEmpty()) LoadState.Error(null) else LoadState.Loading,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ranking.value = _ranking.value.copy(loadState = LoadState.Error(e.message))
                notifyFailure(e)
                return@launch
            }
            fetchRankingForCurrentSelection()
        }
    }

    fun selectRankingMode(mode: ComicRankingMode) {
        if (_ranking.value.selectedMode == mode) return
        // 在途时不并发拉榜，由当前请求收尾补拉。
        _ranking.value = _ranking.value.copy(selectedMode = mode)
        loadRanking()
    }

    fun selectLabel(label: String) {
        if (_ranking.value.selectedLabel == label) return
        // 在途时不并发拉榜，由当前请求收尾补拉。
        _ranking.value = _ranking.value.copy(selectedLabel = label)
        loadRanking()
    }

    fun retry() {
        if (_ranking.value.labels.isEmpty()) loadLabels() else loadRanking()
    }

    fun refreshRanking() {
        if (_ranking.value.labels.isEmpty()) {
            loadLabels()
            return
        }
        if (rankingJob?.isActive == true) return
        rankingJob = viewModelScope.launch {
            fetchRankingForCurrentSelection(isRefresh = true)
        }
    }

    private fun loadRanking() {
        if (_ranking.value.selectedLabel == null || rankingJob?.isActive == true) return
        rankingJob = viewModelScope.launch {
            fetchRankingForCurrentSelection(isRefresh = false)
        }
    }

    private suspend fun fetchRankingForCurrentSelection(isRefresh: Boolean = false) {
        try {
            while (true) {
                val snapshot = _ranking.value
                val label = snapshot.selectedLabel ?: return
                val keepContent = isRefresh && snapshot.loadState is LoadState.Content
                if (keepContent) {
                    _rankingRefreshing.value = true
                } else {
                    _ranking.value = snapshot.copy(loadState = LoadState.Loading)
                }
                try {
                    val items = when (snapshot.selectedMode) {
                        ComicRankingMode.WEEKLY ->
                            comicRepository.api.weeklyRanking(label).data?.ranking.orEmpty()
                        ComicRankingMode.POPULARITY ->
                            comicRepository.api.popularityRanking(label).data?.ranking.orEmpty()
                    }
                    // 等待响应期间切换了选项时，丢弃旧榜单并在下一轮补拉最新选择。
                    if (isRankingSelectionCurrent(snapshot)) {
                        _ranking.value = _ranking.value.copy(loadState = LoadState.Content(items))
                        return
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isRankingSelectionCurrent(snapshot)) {
                        if (!keepContent) {
                            _ranking.value = _ranking.value.copy(loadState = LoadState.Error(e.message))
                        }
                        notifyFailure(e)
                        return
                    }
                }
            }
        } finally {
            _rankingRefreshing.value = false
        }
    }

    private fun isRankingSelectionCurrent(snapshot: ComicRankingState): Boolean {
        val current = _ranking.value
        return current.selectedMode == snapshot.selectedMode && current.selectedLabel == snapshot.selectedLabel
    }

    private fun notifyFailure(e: Exception) {
        trySendMessage(loadFailureMessage(e, R.string.comic_load_failed_reason, R.string.comic_load_failed))
    }
}
