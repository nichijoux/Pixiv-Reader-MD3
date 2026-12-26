package com.pixiv.reader.feature.home

import com.pixiv.reader.core.ui.component.grid.HomeChannels
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.grid.GridIllustCard
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.api.model.Illust
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 首页：推荐瀑布流 + 热门标签 + 关注流。
 * [modifier] 是搜索框共享元素修饰（MainShell 在 NavHost 过渡内构造，用于 hero）。
 */
@Composable
fun HomeRoute(
    onOpenSearch: () -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    modifier: Modifier = Modifier,
    // 主壳「再次点击当前 Tab」回顶信号（计数 key，变化即滚回顶部）
    reselectKey: Int = 0,
    tourActive: Boolean = false,
    searchBarVisible: Boolean = true,
    searchBarHeroEnabled: Boolean = false,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val trendingTags by viewModel.trendingTags.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)
    // 平板详情 pane 的选中 id；手机端不启用恒为 null
    val pane = rememberWorkDetailState()
    // 平板端开启或重看实景引导时收起右栏，避免列表左移让位影响首页聚光灯定位
    LaunchedEffect(tourActive) {
        if (tourActive) pane.close()
    }
    val filter = LocalContentFilter.current
    val refreshing by viewModel.refreshingTabs.collectAsStateWithLifecycle()
    HomeChannels<Illust, TrendingTag>(
        selected = pane.selected, onClose = pane::close,
        active = tab.ordinal, onSelect = { viewModel.selectTab(HomeTab.entries[it]) },
        tags = trendingTags, tagKey = { it.tag.orEmpty() + it.translated_name.orEmpty() },
        tagLabel = { it.translated_name ?: it.tag.orEmpty() }, search = onOpenSearch,
        searchTag = onSearchTag, notifications = onOpenNotifications,
        feed = { index, current ->
            val page = HomeTab.entries[index]
            FeedPage(viewModel.pagedFor(page).collectAsPagedUiState(current),
                { viewModel.retry(page) }, { viewModel.loadMore(page) }, page in refreshing)
        },
        refresh = { viewModel.pullRefresh(HomeTab.entries[it]) }, id = Illust::id,
        filterKey = filter, visible = if (filter.isActive) filter::accepts else null,
        searchModifier = modifier, searchVisible = searchBarVisible, searchHero = searchBarHeroEnabled,
        reselect = reselectKey, messages = { NotificationHost(notificationHost) },
        card = { item, items, dual ->
            GridIllustCard(item, items, { pane.open(it, WorkPaneKind.ILLUST, dual, onOpenIllust) },
                viewModel::toggleIllustFavorite, onOpenUser, onSearchTag)
        },
        detail = {
            pane.Content { target ->
                IllustDetailWithCommentsPane(
                    selectedId = target.id,
                    placeholder = stringResource(R.string.home_pane_placeholder),
                    onOpenUser = onOpenUser,
                    onOpenViewer = onOpenViewer,
                )
            }
        },
    )
}
