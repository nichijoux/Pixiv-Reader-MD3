package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ranking.ui.RankingDateChipRow
import com.pixiv.reader.core.ranking.ui.RankingList
import com.pixiv.reader.core.ranking.ui.RankingScaffold
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelRankingViewModel
import com.pixiv.reader.feature.novel.state.matchesLanguageFilter

/**
 * 小说排行榜全屏页：分段 Tab + 滑动切换（复用 [RankingList]），卡片封面叠名次徽标。
 * 平板（内容区 ≥704dp）走 Master-Detail：列表让位 + 右栏 [NovelDetailPane]（评论/下载内嵌，
 * 返回键三级导航）；小屏单栏点击直接全屏跳详情。
 * 各段 PagedState 独立缓存：切回已加载段不重复请求、无过渡动画；日期与语言筛选互不影响。
 */
@Composable
fun NovelRankingRoute(
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    viewModel: NovelRankingViewModel = hiltViewModel(),
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    val languageFilter by viewModel.session.languageFilter.collectAsStateWithLifecycle()
    // 日期筛选状态：null = 最新榜
    val currentDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    // 同一 backstack entry 作用域：pane 内部按选中项 switchTo，详情/评论/下载弹窗均由 pane 自管
    val detailVm: NovelViewModel = hiltViewModel()
    val commentVm: CommentListViewModel = hiltViewModel()

    RankingScaffold(
        title = stringResource(R.string.novel_ranking_title),
        onBack = onBack,
        selectedDate = currentDate,
        onSelectDate = viewModel::selectDate,
        onOpenWork = onOpenNovel,
        novel = true,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        filters = { RankingLanguageMenu(languageFilter, viewModel.session::selectLanguage) },
        detailPane = { selectedId ->
            NovelDetailPane(
                selectedId = selectedId,
                placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                onOpenReader = onOpenReader,
                onOpenUser = onOpenUser,
                onOpenSeries = onOpenSeries,
                onSearchTag = onSearchTag,
                commentVm = commentVm,
                viewModel = detailVm,
            )
        },
    ) { _, open ->
        val contentFilter = LocalContentFilter.current
        RankingList(
            modes = viewModel.modes,
            session = viewModel.session,
            observe = { it.collectAsStateWithLifecycle().value },
            emptyText = stringResource(R.string.novel_ranking_empty),
            filter = { novel -> contentFilter.accepts(novel) && novel.matchesLanguageFilter(languageFilter) },
            hasContentFilter = contentFilter.isActive,
            filterKey = languageFilter to contentFilter,
            filteredEmptyText = stringResource(R.string.novel_ranking_filter_empty),
            skeleton = { NovelFeedSkeleton(showBannerHeader = false) },
            listHeader = {
                // 日期 chip 行：限宽内容块内，pane 让位时随列表移动
                currentDate?.let { date ->
                    RankingDateChipRow(
                        date = date,
                        onSelectDate = viewModel::selectDate,
                        onClear = { viewModel.selectDate(null) },
                    )
                }
            },
        ) { item, rank ->
            NovelCard(
                novel = item.toCardData(),
                rank = rank,
                onClick = { open(item.id) },
                onOpenAuthor = { item.user?.id?.let(onOpenUser) },
                onToggleFavorite = { fav -> viewModel.toggleNovelFavorite(item.id, fav) },
                onTagClick = onSearchTag,
                onSeriesClick = { item.series?.id?.let(onOpenSeries) },
                modifier = Modifier.padding(bottom = Spacing.smPlus),
            )
        }
    }
}
