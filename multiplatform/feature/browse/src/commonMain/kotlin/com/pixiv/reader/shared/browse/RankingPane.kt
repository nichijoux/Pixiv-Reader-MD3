package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ranking.ui.*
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
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch

@Composable
private fun rememberRankings(state: BrowseState): RankingSession<Work, Results> {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val base = state.initial
    val rules = remember(prefs, base) { prefs.feedFilter(base) }
    val session = remember(state, app.catalog, rules) {
        val source = app.catalog to rules
        val old = state.rankings
        if (old != null && state.rankingSource == source) old else {
            old?.invalidate()
            val initial = state.query.rankingQuery()
            RankingSession(
                initial.board, initial.board.modes,
                create = { key ->
                    val q = base.copy(sort = key.mode, date = key.date.orEmpty())
                    Results().also { it.controllerFor(app, q, rules) }
                },
                controller = { checkNotNull(it.controller).pages },
                launch = { app.runTask(block = it) },
                first = { results, _ -> checkNotNull(results.controller).load() },
                initial = initial,
            ).also {
                state.rankings = it
                state.rankingSource = source
            }
        }
    }
    LaunchedEffect(session, prefs.novelDefaultLanguage) {
        session.defaultLanguage(NovelLanguageFilter.from(prefs.novelDefaultLanguage))
    }
    return session
}

private fun BrowseState.selectDate(session: RankingSession<Work, Results>, date: String?) {
    session.selectDate(date)
    choose(query.copy(date = session.selectedDate.value.orEmpty()))
}

@Composable
internal fun RankingTitle(state: BrowseState, back: () -> Unit) {
    val session = rememberRankings(state)
    RankingTopBar(
        title = stringResource(state.query.feed.label()), onBack = back,
        selectedDate = session.selectedDate.collectAsState().value,
        onSelectDate = { state.selectDate(session, it) },
    ) {
        if (state.query.feed == Feed.NOVEL_RANK) {
            RankingLanguageMenu(session.languageFilter.collectAsState().value, session::selectLanguage)
        }
    }
}

@Composable
internal fun RankingPane(state: BrowseState, open: (Work) -> Unit) {
    val q = state.query
    val prefs by LocalApp.current.library.preferences.collectAsState()
    val session = rememberRankings(state)
    val modes = when (q.feed) {
        Feed.ILLUST_RANK -> ILLUST_MODES
        Feed.MANGA_RANK -> MANGA_MODES
        Feed.NOVEL_RANK -> NOVEL_MODES
        Feed.AI_RANK -> AI_MODES
        else -> PERIOD_MODES
    }
    val novel = q.feed == Feed.NOVEL_RANK
    val language by session.languageFilter.collectAsState()
    val empty = stringResource(when (q.feed) {
        Feed.AI_RANK -> Res.string.ranking_ai_empty
        Feed.ERA_RANK -> Res.string.ranking_era_empty
        Feed.WALLPAPER_RANK -> Res.string.ranking_wallpaper_empty
        Feed.NOVEL_RANK -> Res.string.novel_ranking_empty
        else -> Res.string.artwork_ranking_empty
    })
    val menu = remember { WorkMenu() }
    WorkMenuHost(menu)
    key(session) {
        RankingList(
            modes = modes, session = session,
            onSelected = { state.choose(q.copy(sort = it)) },
            listHeader = { EraHeader(q.date.ifBlank { null }, q.feed == Feed.ERA_RANK) { state.selectDate(session, it) } },
            emptyText = empty, errorText = stringResource(Res.string.load_more_failed_retry),
            filter = when {
                novel -> { work -> language.matchesNovel(work.language, work.title, work.caption) }
                q.feed == Feed.WALLPAPER_RANK -> { work -> session.board.acceptsSize(work.width, work.height) }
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
                    state.selection?.key == item.key, false, rank, false, open)
            }
        }
    }
}
