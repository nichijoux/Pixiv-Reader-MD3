package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.list.CreatorListPage
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.ui.component.list.feedPage
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.UserRankingViewModel

@Composable
fun UserRankingRoute(
    pages: PageActions,
    viewModel: UserRankingViewModel = hiltViewModel(),
) {
    val page = viewModel.users.feedPage(viewModel.viewModelScope)
    val cards = userCards(pages)
    CreatorListPage(
        title = stringResource(R.string.ranking_user_title),
        emptyText = stringResource(R.string.ranking_user_empty),
        state = page.state,
        id = { it.work.id },
        onBack = pages.back,
        onRetry = page.retry,
        onLoadMore = page.more,
    ) { cards.Card(it) }
}
