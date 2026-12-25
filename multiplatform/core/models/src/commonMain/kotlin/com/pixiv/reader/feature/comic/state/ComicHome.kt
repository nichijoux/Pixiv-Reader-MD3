package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.SiteSection
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.network.comic.ComicSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ComicHome(
    private val scope: CoroutineScope,
    private val site: ComicSource,
    mode: ComicRankingMode = ComicRankingMode.WEEKLY,
    label: String? = null,
    private val refreshFailed: () -> Unit,
) {
    val top = SiteSection<ComicFront>(scope, refreshFailed)
    private val _ranking = MutableStateFlow(ComicRankingPage(selectedMode = mode, selectedLabel = label))
    val ranking = _ranking.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val rankingRefreshing = _refreshing.asStateFlow()
    private var job: Job? = null

    fun start() {
        loadTop(false)
        loadRanking()
    }

    fun loadTop(refresh: Boolean) = top.load(refresh, site::front)

    fun selectRankingMode(mode: ComicRankingMode) {
        if (mode != ranking.value.selectedMode) change(ranking.value.copy(selectedMode = mode))
    }

    fun selectLabel(label: String) {
        if (label in ranking.value.labels && label != ranking.value.selectedLabel) change(ranking.value.copy(selectedLabel = label))
    }

    private fun change(page: ComicRankingPage) {
        job?.cancel()
        job = null
        _refreshing.value = false
        _ranking.value = page.copy(loadState = LoadState.Loading)
        loadRanking()
    }

    fun retry() = loadRanking()
    fun refreshRanking() = loadRanking(refresh = true)

    // 标签与榜单分开恢复。榜单失败重试沿用有效标签，只有缺少标签时重新查询。
    private fun loadRanking(refresh: Boolean = false) {
        if (job?.isActive == true) return
        val initial = ranking.value
        val keep = refresh && initial.loadState is LoadState.Content
        _refreshing.value = keep
        if (!keep) _ranking.value = initial.copy(loadState = LoadState.Loading)
        job = scope.launch {
            try {
                val options = initial.labels.ifEmpty { site.labels() }
                ensureActive()
                val label = initial.selectedLabel?.takeIf { it in options } ?: options.first()
                val page = ranking.value.copy(labels = options, selectedLabel = label)
                _ranking.value = page
                val rows = site.rankings(label, page.selectedMode == ComicRankingMode.WEEKLY)
                ensureActive()
                _ranking.value = page.copy(loadState = LoadState.Content(rows))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                if (keep) refreshFailed() else _ranking.value = ranking.value.copy(loadState = LoadState.Error())
            } finally {
                if (isActive) _refreshing.value = false
            }
        }
    }
}
