package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.core.ui.component.layout.Overlay
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SearchType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverRoute(
    pages: PageActions,
    detailPane: @Composable (WorkDetailTarget, (String) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String? = null,
    // 仅 initialQuery 非空时生效；null 不切换当前类型
    initialTagType: TagType? = null,
    initialSearchSequence: Int = 0,
    viewModel: DiscoverViewModel = hiltViewModel(),
) {
    val session = viewModel.session
    val type by session.type.collectAsStateWithLifecycle()
    val submittedSearch by session.submittedSearch.collectAsStateWithLifecycle()
    val detail = rememberWorkDetailState(type, submittedSearch)
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    LaunchedEffect(viewModel, initialQuery, initialTagType, initialSearchSequence) {
        val targetType = initialTagType?.search
        session.delivery.take(initialQuery, targetType, initialSearchSequence)?.let {
            session.submitInput(pages, it, targetType)
        }
    }

    // 发现页在 MainShell 中隐藏底栏，顶部避开状态栏，底部由各子列表 contentPadding 沉浸直通导航栏
    detail.Overlay(
        detail = { target ->
            detailPane(target) { tag ->
                detail.close()
                session.submit(tag, target = if (target.isNovel) SearchType.NOVEL else SearchType.ILLUST)
            }
        },
        modifier = Modifier.statusBarsPadding(),
    ) { dual ->
        DiscoverPage(
            session, userCards(pages), openWork = { detail.openWork(it, dual, pages) },
            suggestion = pages::openWork, tag = { session.submit(it) }, fieldModifier = modifier,
            trends = viewModel.trends,
            records = viewModel.records, contentFilter = LocalFeedFilter.current.content,
            selectedId = detail.selected?.id, closeDetail = detail::close,
            batch = viewModel.batch, report = viewModel::reportBatch,
            enqueueImages = viewModel::downloadSelectedIllusts,
        )
    }
}
