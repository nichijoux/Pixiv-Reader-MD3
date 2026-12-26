package com.pixiv.reader.feature.follow.ui

import com.pixiv.reader.feature.follow.data.FollowUserSorter
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.follow.R
import com.pixiv.reader.feature.follow.data.FollowFeedMerger
import com.pixiv.reader.feature.follow.data.FollowFeedItem
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.feature.follow.state.FollowViewModel

/**
 * 手机/平板统一左右结构：左列用户侧栏固定，右列三段页签 + 详情 pane。
 * 小说/系列 pane 由 app 组合根经槽位注入。
 * 本页无 Scaffold/TopAppBar，pane 侧需自行 statusBarsPadding，才能与其它宿主「pane 从顶栏下方起步」对齐。
 */
@Composable
fun FollowRoute(
    pages: PageActions,
    reselectKey: Int = 0,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
    novelDetailPane: NovelPaneSlot,
    seriesDetailPane: SeriesPaneSlot,
    viewModel: FollowViewModel = hiltViewModel(),
) {
    val pane = rememberWorkDetailState()
    val filter = LocalContentFilter.current
    val sort by viewModel.followSortMode.collectAsStateWithLifecycle()
    FollowScreen(
        pane, viewModel.session, viewModel.people,
        creators = { users ->
            remember(users, sort) {
                FollowUserSorter.sort(users, sort).mapNotNull { row ->
                    row.user?.let { Creator(it.id, it.name.orEmpty(), it.profile_image_urls?.best()) }
                }
            }
        },
        filterKey = filter, rows = FollowFeedMerger::filter, itemKey = { it.key }, reselect = reselectKey,
        visible = if (!filter.isActive) null else ({ item ->
            when (item) {
                is FollowFeedItem.IllustItem -> filter.accepts(item.illust)
                is FollowFeedItem.NovelItem -> filter.accepts(item.novel)
            }
        }),
        item = { item, visible, dual ->
            FollowFeedItemCard(
                item, visible, Modifier.fillMaxWidth(), onSearchTag,
                onOpenIllust = { pane.open(it, WorkPaneKind.ILLUST, dual, pages::openIllust) },
                onOpenNovel = { pane.open(it, WorkPaneKind.NOVEL, dual, pages::openNovel) },
                onOpenUser = pages::openUser,
                onOpenSeries = { pane.open(it, WorkPaneKind.SERIES, dual, pages::openSeries) },
                onToggleIllustFavorite = viewModel::toggleIllustFavorite,
                onToggleNovelFavorite = viewModel::toggleNovelFavorite,
            )
        },
        detail = {
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                MixedWorkDetailPane(
                    pane, stringResource(R.string.follow_detail_placeholder), pages::openUser, onOpenViewer,
                    onSearchTag, novelDetailPane, seriesDetailPane,
                )
            }
        },
    )
}
