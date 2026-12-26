package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.feature.bookmark.SearchBatchBar
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.card.UserEntryCard
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.destination
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.WorkDetailOverlay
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
    val hotTags by viewModel.hotTags.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    fun openLinkOrSearch(input: String, targetType: SearchType? = null) {
        pages.searchOrOpen(input, PixivUrlParser.parse(input)?.destination()) {
            session.submit(it, target = targetType)
        }
    }

    LaunchedEffect(viewModel, initialQuery, initialTagType, initialSearchSequence) {
        val targetType = initialTagType?.search
        session.delivery.take(initialQuery, targetType, initialSearchSequence)?.let {
            openLinkOrSearch(it, targetType)
        }
    }

    // 发现页在 MainShell 中隐藏底栏，顶部避开状态栏，底部由各子列表 contentPadding 沉浸直通导航栏
    WorkDetailOverlay(
        state = detail,
        onOpenIllust = pages::openIllust,
        onOpenNovel = pages::openNovel,
        detailPane = { target ->
            detailPane(target) { tag ->
                detail.close()
                session.submit(tag, target = if (target.isNovel) SearchType.NOVEL else SearchType.ILLUST)
            }
        },
        modifier = Modifier.statusBarsPadding(),
    ) { openIllust, openNovel ->
        DiscoverPage(
            session, options, PixivUrlParser::parse, { openLinkOrSearch(it) },
            pages, fieldModifier = modifier,
            hotTags = hotTags.map { it.tag to (it.translated_name ?: it.tag.orEmpty()) },
            records = viewModel.records, work = UserEntry::work, contentFilter = LocalContentFilter.current,
            selectedId = detail.selected?.id, closeDetail = detail::close,
            selectionBar = { page, selection, visible, items ->
                SearchBatchBar(
                    session, selection, visible, items, UserEntry::work, viewModel.favoriteActions, viewModel.batch,
                    defaultPrivate = { viewModel.favoriteActions.defaultPrivate }, report = viewModel::reportBatch,
                    known = UserEntry::confirmedBookmark,
                    enqueue = if (page == SearchType.ILLUST) viewModel::downloadSelectedIllusts else null,
                )
            },
        ) { row, items, cardModifier, checked, toggle ->
            UserEntryCard(
                row, items, pages,
                onClick = {
                    val work = row.work
                    when {
                        work.isImage -> openIllust(work.id)
                        work.isNovel -> openNovel(work.id)
                        else -> pages.openUser(work.id)
                    }
                },
                modifier = cardModifier, selected = checked, select = toggle, tag = { session.submit(it) },
            )
        }
    }
}
