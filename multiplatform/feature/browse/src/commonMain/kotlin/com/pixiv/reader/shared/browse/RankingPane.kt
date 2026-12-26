package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ranking.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
private fun rememberRankings(state: BrowseState): RankingSession<Work> {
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
                launch = { app.runTask(block = it) },
                fetch = { key, cursor -> app.catalog.fetch(key.query(), cursor) },
                keyOf = Work::key, accepts = { rules.accepts(base, it) }, preserve = true,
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

@Composable
internal fun RankingPane(state: BrowseState) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session = rememberRankings(state)
    key(session) {
        RankingPage(
            session, state.pane, app.back, work = { it }, preview = { it }, onOpen = app::openWork,
            detail = { WorkDetail(it, close = state.pane::close, onRelated = state.pane::replace) },
            errorText = stringResource(Res.string.load_more_failed_retry),
            onQuery = { mode, date -> state.choose(state.query.copy(sort = mode, date = date.orEmpty())) },
        ) { item, rank, open, _ ->
            FeedCard(item, prefs, state.selection?.key == item.key, null, { open() }, rank = rank)
        }
    }
}
