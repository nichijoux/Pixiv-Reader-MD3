package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.card.novelCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.api.model.Novel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelFeedViewModel
import com.pixiv.reader.feature.novel.state.matchesLanguageFilter

/**
 * 小说 Tab：推荐 / 关注 / 追更 三段页签 + 推荐页排行榜入口 banner。
 * 三流各自独立 PagedState（数据驻留 VM），关注/追更首次进入才加载；初始页由「我的-浏览设置-小说默认页」决定。
 */
@Composable
fun NovelRoute(
    pages: PageActions,
    reselectKey: Int = 0,
    onSearchTag: (String) -> Unit,
    onResumeLocal: (Long, String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenCover: (String) -> Unit,
    viewModel: NovelFeedViewModel = hiltViewModel(),
) {
    val recentReading by viewModel.reading.entries.collectAsStateWithLifecycle()
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri.toString())
    }
    val pane = rememberWorkDetailState()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    val language = LocalFeedFilter.current.language
    val filter = LocalFeedFilter.current.content
    NovelChannels<Novel>(
        pane = pane, onBack = pane::back,
        messages = { NotificationHost(notificationHostState, Modifier.navigationBarsPadding()) },
        onOpenDocument = {
            openDocument.launch(arrayOf(
                "text/plain", "text/markdown", "text/x-markdown", "application/epub+zip", "application/octet-stream",
            ))
        },
        cards = novelCards(pages), searchTag = onSearchTag, reselect = reselectKey,
        readDefault = viewModel::loadDefaultTab, channels = viewModel.channels,
        observe = { it.collectAsStateWithLifecycle().value },
        filterKey = filter to language,
        filter = if (filter.isActive || language != NovelLanguageFilter.ALL) ({ tab, book ->
            filter.accepts(book) && (tab != NovelChannel.RECOMMEND || book.matchesLanguageFilter(language))
        }) else null,
        watches = viewModel.watches, maskedTitle = stringResource(R.string.novel_watchlist_masked),
        favorite = { work, enabled -> viewModel.controls.bookmark(work, enabled, viewModel.defaultPrivate) },
        recent = {
            ContinueReadingLayout(
                shelf = viewModel.reading,
                entries = recentReading,
                onOpenReader = { entry ->
                    if (entry.sourceKey.isEmpty()) pages.openReader(entry.novelId)
                    else onResumeLocal(entry.novelId, entry.sourceKey)
                },
            )
        },
        detail = {
            // 同一 backstack entry 作用域
            val detailVm: NovelViewModel = hiltViewModel()
            val commentVm: CommentListViewModel = hiltViewModel()
            pane.Content { target ->
                if (target.isNovel) {
                    NovelDetailPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                        pages = pages,
                        onSearchTag = onSearchTag,
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        commentVm = commentVm,
                        viewModel = detailVm,
                    )
                } else {
                    NovelSeriesPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_series_pane_placeholder),
                        onOpenNovel = { pane.push(it, WorkPaneKind.NOVEL) },
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        pages = pages,
                        onOpenCover = onOpenCover,
                        onSearchTag = onSearchTag,
                        viewModel = hiltViewModel(),
                    )
                }
            }
        },
    )
}
