package com.pixiv.reader.feature.follow.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.core.common.config.compareFollowNames
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.comment.ui.MixedWorkDetailPane
import com.pixiv.reader.core.comment.ui.NovelPaneSlot
import com.pixiv.reader.core.comment.ui.SeriesPaneSlot
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.follow.R
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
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
    onSearchTag: (String) -> Unit = {},
    novelDetailPane: NovelPaneSlot,
    seriesDetailPane: SeriesPaneSlot,
    viewModel: FollowViewModel = hiltViewModel(),
) {
    val pane = rememberWorkDetailState()
    val filter = LocalFeedFilter.current.content
    FollowScreen(
        pane, viewModel.following, ::compareFollowNames, filterKey = filter, reselect = reselectKey,
        visible = if (!filter.isActive) null else ({ filter.acceptsWork(it.work.adult, it.work.ai) }),
        cards = userCards(pages), tag = onSearchTag,
        detail = {
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                MixedWorkDetailPane(
                    pane, stringResource(R.string.follow_detail_placeholder), pages,
                    onSearchTag, novelDetailPane, seriesDetailPane,
                )
            }
        },
    )
}
