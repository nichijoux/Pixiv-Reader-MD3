package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ranking.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
private fun rememberRankings(state: BrowseState): RankingSession<Work> {
    val app = LocalApp.current

    val base = state.initial
    val rules = base.channelRules(LocalFeedFilter.current)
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
    val language = LocalFeedFilter.current.language
    LaunchedEffect(session, language) { session.defaultLanguage(language) }
    return session
}

@Composable
internal fun RankingPane(state: BrowseState) {
    val session = rememberRankings(state)
    key(session) {
        RankingPage(
            session, state.pane, desktopCards(state.selection),
            detail = { WorkDetail(it, close = state.pane::close, onRelated = state.pane::replace) },
            errorText = stringResource(Res.string.load_more_failed_retry),
            onQuery = { mode, date -> state.choose(state.query.copy(sort = mode, date = date.orEmpty())) },
        )
    }
}
