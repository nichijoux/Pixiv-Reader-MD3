package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.ranking.ui.*
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentTitle
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.AI_MODES
import com.pixiv.reader.feature.discover.state.PERIOD_MODES
import com.pixiv.reader.feature.discover.ui.EraHeader
import com.pixiv.reader.feature.manga.ILLUST_MODES
import com.pixiv.reader.feature.manga.MANGA_MODES
import com.pixiv.reader.feature.novel.state.NOVEL_MODES
import com.pixiv.reader.feature.novel.ui.NovelFeedSkeleton
import com.pixiv.reader.feature.novel.ui.RankingLanguageMenu
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RankingTitle(state: BrowseState, back: () -> Unit) {
    val q = state.query
    TopAppBar(
        modifier = Modifier.heroReturnChrome(),
        title = { AdaptiveContentTitle(stringResource(q.feed.label())) },
        navigationIcon = { BackIconButton(onClick = back) },
        actions = {
            if (q.feed == Feed.NOVEL_RANK) {
                val prefs by LocalApp.current.library.preferences.collectAsState()
                RankingLanguageMenu(state.rankingLanguage ?: NovelLanguageFilter.from(prefs.novelDefaultLanguage)) {
                    state.rankingLanguage = it
                }
            }
            RankingDatePickerButton(q.date.ifBlank { null }, { state.choose(q.copy(date = it.orEmpty())) })
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
internal fun RankingPane(state: BrowseState, open: (Work) -> Unit) {
    val q = state.query
    val prefs by LocalApp.current.library.preferences.collectAsState()
    val scope = rememberCoroutineScope()
    val modes = when (q.feed) {
        Feed.ILLUST_RANK -> ILLUST_MODES
        Feed.MANGA_RANK -> MANGA_MODES
        Feed.NOVEL_RANK -> NOVEL_MODES
        Feed.AI_RANK -> AI_MODES
        else -> PERIOD_MODES
    }
    val novel = q.feed == Feed.NOVEL_RANK
    val language = state.rankingLanguage ?: NovelLanguageFilter.from(prefs.novelDefaultLanguage)
    val empty = stringResource(when (q.feed) {
        Feed.AI_RANK -> Res.string.ranking_ai_empty
        Feed.ERA_RANK -> Res.string.ranking_era_empty
        Feed.WALLPAPER_RANK -> Res.string.ranking_wallpaper_empty
        Feed.NOVEL_RANK -> Res.string.novel_ranking_empty
        else -> Res.string.artwork_ranking_empty
    })
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    RankingPager(
        modes = modes,
        initialPage = modes.indexOfFirst { it.value == q.sort }.coerceAtLeast(0),
        onModeSelect = { state.choose(q.copy(sort = it)) },
        stateKey = q.date,
        listHeader = {
            EraHeader(q.date.ifBlank { null }, q.feed == Feed.ERA_RANK) {
                state.choose(q.copy(date = it.orEmpty()))
            }
        },
    ) { mode, activated ->
        val query = q.copy(sort = mode.value)
        val controller = rememberFeedController(query, prefs, state.results(query))
        val page by controller.state.collectAsState()
        LaunchedEffect(controller, activated) {
            if (activated && !controller.state.value.loaded) controller.load()
        }
        RankingContent(
            mode = mode,
            isActivated = activated,
            items = page.items,
            isLoading = !page.loaded && !page.error,
            isLoadingMore = page.busy && page.loaded,
            hasMore = page.cursor != null,
            error = if (page.error) stringResource(Res.string.load_more_failed_retry) else null,
            onRetry = { scope.launch { controller.load() } },
            onLoadMore = { scope.launch { controller.load(more = true) } },
            emptyText = empty,
            filter = when {
                novel -> { work -> language.matchesNovel(work.language, work.title, work.caption) }
                q.feed == Feed.WALLPAPER_RANK -> { work -> work.width > work.height && work.width >= 1920 }
                else -> null
            },
            filterKey = language,
            filteredEmptyText = if (novel) stringResource(Res.string.novel_ranking_filter_empty) else empty,
            gridMinColumnWidth = if (novel) null else RANKING_GRID_MIN_COLUMN_WIDTH,
            skeleton = {
                if (novel) NovelFeedSkeleton(showBannerHeader = false) else RankingIllustSkeleton()
            },
        ) { item, rank ->
            Box(if (novel) Modifier.padding(bottom = Spacing.smPlus) else Modifier) {
                WorkCard(item, menu, prefs.compact, item.blockKey in prefs.blockedWorks,
                    state.selection?.key == item.key, false, page.ranks[item.key] ?: rank, false, open)
            }
        }
    }
}
