package com.pixiv.reader.core.ranking.ui

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.core.ui.component.layout.WorkPane
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import com.pixiv.reader.core.datastore.AccountFlag
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.shared.design.LocalReaderFlags
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.AI_MODES
import com.pixiv.reader.feature.discover.state.PERIOD_MODES
import com.pixiv.reader.feature.discover.ui.EraHeader
import com.pixiv.reader.feature.manga.ILLUST_MODES
import com.pixiv.reader.feature.manga.MANGA_MODES
import com.pixiv.reader.feature.novel.state.NOVEL_MODES
import com.pixiv.reader.feature.novel.ui.NovelFeedSkeleton
import com.pixiv.reader.feature.novel.ui.RankingLanguageMenu
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.StateFlow

val RankingBoard.workModes get() = when (this) {
    RankingBoard.ILLUST -> ILLUST_MODES
    RankingBoard.MANGA -> MANGA_MODES
    RankingBoard.NOVEL -> NOVEL_MODES
    RankingBoard.AI -> AI_MODES
    RankingBoard.ERA, RankingBoard.WALLPAPER -> PERIOD_MODES
    RankingBoard.USERS -> error("用户榜不分作品模式")
}

val RankingBoard.title get() = when (this) {
    RankingBoard.ILLUST -> Res.string.illust_ranking_title
    RankingBoard.MANGA -> Res.string.manga_ranking_title
    RankingBoard.NOVEL -> Res.string.novel_ranking_title
    RankingBoard.AI -> Res.string.ranking_ai_title
    RankingBoard.ERA -> Res.string.ranking_era_title
    RankingBoard.WALLPAPER -> Res.string.ranking_wallpaper_title
    RankingBoard.USERS -> Res.string.ranking_user_title
}

@Composable
fun <T : WorkEntry, P : Any> RankingPage(
    session: RankingSession<T>,
    pane: WorkPane<P>,
    cards: WorkCards<T, *>,
    detail: @Composable (P) -> Unit,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    filterKey: Any? = null,
    contentFilter: ((T) -> Boolean)? = null,
    errorText: String? = null,
    onQuery: (mode: String, date: String?) -> Unit = { _, _ -> },
    notifications: @Composable (Modifier) -> Unit = {},
    height: Dp? = null,
    favorite: ((Work, Boolean) -> Unit)? = null,
) {
    val board = session.board
    val novel = board == RankingBoard.NOVEL
    val flags = if (board == RankingBoard.ILLUST) LocalReaderFlags.current else null
    val multiPageOnly = flags?.enabled(AccountFlag.RankingMultiPageOnly) == true
    val language by session.languageFilter.collectAsState()
    val date by session.selectedDate.collectAsState()
    val selectDate = { value: String? ->
        session.selectDate(value)
        onQuery(session.currentMode, session.selectedDate.value)
    }
    val empty = stringResource(when (board) {
        RankingBoard.AI -> Res.string.ranking_ai_empty
        RankingBoard.ERA -> Res.string.ranking_era_empty
        RankingBoard.WALLPAPER -> Res.string.ranking_wallpaper_empty
        RankingBoard.NOVEL -> Res.string.novel_ranking_empty
        else -> Res.string.artwork_ranking_empty
    })
    val visible = board.displayFilter(language, multiPageOnly, contentFilter)
    SideEffect { session.browseFilter = visible }
    RankingScaffold(
        stringResource(board.title), cards.pages.back, date, selectDate, pane, notifications,
        filters = {
            if (novel) RankingLanguageMenu(language, session::selectLanguage)
            if (flags != null) {
                CompactFilterChip(
                    label = stringResource(Res.string.ranking_multi_page_only),
                    selected = multiPageOnly,
                    onClick = { flags.set(AccountFlag.RankingMultiPageOnly, !multiPageOnly) },
                    role = Role.Checkbox, reselectAllowed = true,
                )
            }
        },
        detailPane = detail,
    ) { dual ->
        val browse = { session.loaded() }
        RankingList(
            modes = board.workModes, session = session, observe = observe,
            onSelected = { onQuery(it, date) },
            listHeader = { EraHeader(date, board == RankingBoard.ERA, selectDate) },
            emptyText = empty, errorText = errorText, filter = visible,
            filterKey = Triple(language, multiPageOnly, filterKey),
            hasContentFilter = contentFilter != null || multiPageOnly,
            filteredEmptyText = when {
                novel -> stringResource(Res.string.novel_ranking_filter_empty)
                multiPageOnly -> stringResource(Res.string.ranking_multi_page_empty)
                else -> empty
            },
            gridMinColumnWidth = if (novel) null else RANKING_GRID_MIN_COLUMN_WIDTH,
            skeleton = {
                if (novel) NovelFeedSkeleton(showBannerHeader = false)
                else RankingIllustSkeleton(gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH)
            },
        ) { item, rank ->
            Box(if (novel) Modifier.padding(bottom = Spacing.smPlus) else Modifier) {
                cards.Card(
                    item, visible = browse.takeUnless { dual || novel }, rank = rank, height = height,
                    favorite = favorite,
                    tag = if (novel) cards.pages::searchNovelTag else cards.pages::searchIllustTag,
                    open = { pane.openWork(item.work, dual, cards.pages) },
                )
            }
        }
    }
}
