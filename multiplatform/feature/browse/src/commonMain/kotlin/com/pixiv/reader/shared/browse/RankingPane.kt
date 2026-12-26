package com.pixiv.reader.shared.browse

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ranking.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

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

@Composable
internal fun RankingPane(state: BrowseState) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session = rememberRankings(state)
    key(session) {
        RankingPage(
            session, state.pane, app.back, preview = { it }, onOpen = { app.navigate(Destination.Detail(it)) },
            detail = { WorkDetail(it, close = state.pane::close, onRelated = state.pane::replace) },
            languageMatches = { language, work -> language.matchesNovel(work.language, work.title, work.caption) },
            sizeMatches = { session.board.acceptsSize(it.width, it.height) },
            errorText = stringResource(Res.string.load_more_failed_retry),
            onQuery = { mode, date -> state.choose(state.query.copy(sort = mode, date = date.orEmpty())) },
        ) { item, rank, open, _ ->
            FeedCard(item, prefs, state.selection?.key == item.key, null, { open() }, rank = rank)
        }
    }
}
