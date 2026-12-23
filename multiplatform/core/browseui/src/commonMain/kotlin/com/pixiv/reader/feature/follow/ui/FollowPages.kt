package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun FollowPages(
    state: PagerState,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable (type: FollowType, current: Boolean) -> Unit,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        FeedPager(state, isRefreshing, onRefresh, header = { select ->
            PrimaryTabRow(
                selectedTabIndex = state.currentPage,
                modifier = Modifier.statusBarsPadding().heroReturnChrome(),
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                FollowType.entries.forEachIndexed { index, type ->
                    val label = when (type) {
                        FollowType.ALL -> Res.string.follow_tab_all
                        FollowType.NOVEL -> Res.string.follow_tab_novel
                        FollowType.ILLUST -> Res.string.follow_tab_illust
                    }
                    Tab(
                        selected = state.currentPage == index,
                        onClick = { select(index) },
                        text = { Text(stringResource(label)) },
                    )
                }
            }
        }) { page, current -> content(FollowType.entries[page], current) }
    }
}
