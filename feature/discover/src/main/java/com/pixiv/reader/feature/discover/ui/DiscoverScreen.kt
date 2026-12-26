package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.parse.PixivLinkType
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
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenMangaSeries: (Long) -> Unit,
    detailPane: @Composable (WorkDetailTarget, (String) -> Unit) -> Unit,
    onOpenPixivision: () -> Unit = {},
    onOpenUserRanking: () -> Unit = {},
    onOpenAiRanking: () -> Unit = {},
    onOpenEraRanking: () -> Unit = {},
    onOpenWallpaperRanking: () -> Unit = {},
    onOpenReverseSearch: () -> Unit = {},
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
        val link = PixivUrlParser.parse(input)
        when (link?.type) {
            PixivLinkType.NOVEL -> onOpenNovel(link.id)
            PixivLinkType.SERIES -> onOpenSeries(link.id)
            PixivLinkType.MANGA_SERIES -> onOpenMangaSeries(link.id)
            PixivLinkType.ILLUST -> onOpenIllust(link.id)
            PixivLinkType.USER -> onOpenUser(link.id)
            PixivLinkType.TAG -> {
                val tag = link.tag.orEmpty()
                if (tag.isNotBlank()) {
                    session.submit(tag, target = targetType)
                }
            }
            null -> session.submit(input, target = targetType)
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
        onOpenIllust = onOpenIllust,
        onOpenNovel = onOpenNovel,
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
            onOpenReverseSearch, onOpenNovel, onOpenIllust, onOpenUser, onOpenSeries, fieldModifier = modifier,
            idle = {
                DiscoverIdleLayout(
                    hotTags = hotTags.map { it.tag to (it.translated_name ?: it.tag.orEmpty()) },
                    records = viewModel.records,
                    history = viewModel.records.recent.collectAsStateWithLifecycle().value,
                    savedSearches = viewModel.records.saved.collectAsStateWithLifecycle().value,
                    options = options,
                    onSearch = { session.submit(it) },
                    onOpenSaved = { session.submit(it.keyword, it.type, it.filters) },
                    onOpenPixivision = onOpenPixivision,
                    onOpenUserRanking = onOpenUserRanking,
                    onOpenAiRanking = onOpenAiRanking,
                    onOpenEraRanking = onOpenEraRanking,
                    onOpenWallpaperRanking = onOpenWallpaperRanking,
                    onOpenReverseSearch = onOpenReverseSearch,
                )
            },
        ) {
            SearchResultPager(viewModel, submittedSearch, detail, openIllust, openNovel, onOpenUser, onOpenSeries)
        }
    }
}
