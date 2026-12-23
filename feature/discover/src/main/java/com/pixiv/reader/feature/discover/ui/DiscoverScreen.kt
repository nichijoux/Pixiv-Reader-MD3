package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.common.parse.parseNumericId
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
    viewModel: DiscoverViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val type by viewModel.type.collectAsStateWithLifecycle()
    val hasSearched by viewModel.hasSearched.collectAsStateWithLifecycle()
    val submittedSearch by viewModel.submittedSearch.collectAsStateWithLifecycle()
    val detail = rememberWorkDetailState(type, submittedSearch)
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val hotTags by viewModel.hotTags.collectAsStateWithLifecycle()
    val history by viewModel.searchHistory.collectAsStateWithLifecycle()
    val toolOptions by viewModel.toolOptions.collectAsStateWithLifecycle()
    val genreOptions by viewModel.genreOptions.collectAsStateWithLifecycle()
    val langOptions by viewModel.langOptions.collectAsStateWithLifecycle()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    var showFilter by remember { mutableStateOf(false) }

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
                    viewModel.submitSearch(tag, targetType = targetType)
                }
            }
            null -> viewModel.submitSearch(input, targetType = targetType)
        }
    }

    val submitSearch: () -> Unit = { openLinkOrSearch(query) }

    // 阅读器返回或旋转时不能重放最初的标签，覆盖当前会话并重置已加载的分页。
    var launchConsumed by key(viewModel, initialQuery, initialTagType) {
        rememberSaveable { mutableStateOf(false) }
    }
    LaunchedEffect(initialQuery, initialTagType) {
        if (!launchConsumed && !initialQuery.isNullOrBlank()) {
            launchConsumed = true
            val targetType = when (initialTagType) {
                TagType.NOVEL -> SearchType.NOVEL
                TagType.ILLUST -> SearchType.ILLUST
                null -> null
            }
            openLinkOrSearch(initialQuery, targetType = targetType)
        }
    }

    val activeFilterCount = activeSearchFilters(type, filters, genreOptions, langOptions).size
    val parsedLink = remember(query) { if (query.isBlank()) null else PixivUrlParser.parse(query) }

    // 发现页在 MainShell 中隐藏底栏，顶部避开状态栏，底部由各子列表 contentPadding 沉浸直通导航栏
    WorkDetailOverlay(
        state = detail,
        onOpenIllust = onOpenIllust,
        onOpenNovel = onOpenNovel,
        detailPane = { target ->
            detailPane(target) { tag ->
                detail.close()
                viewModel.submitSearch(tag, targetType = if (target.isNovel) SearchType.NOVEL else SearchType.ILLUST)
            }
        },
        modifier = Modifier.statusBarsPadding(),
    ) { openIllust, openNovel ->
        Column(modifier = Modifier.fillMaxSize()) {
            // 外部 modifier 直接挂到药丸输入框本体（而非含筛选按钮的整行），避免 hero 变形末帧按钮跳变
            SearchField(
                query = query,
                onQueryChange = viewModel::onQueryChange,
                onSearch = submitSearch,
                onClear = viewModel::clearSearch,
                onOpenFilter = { showFilter = true },
                onOpenReverseSearch = onOpenReverseSearch,
                showFilter = type != SearchType.USER,
                activeFilterCount = activeFilterCount,
                fieldModifier = modifier,
            )

            when {
                hasSearched && query.isNotBlank() -> SearchResultPager(
                    viewModel = viewModel,
                    submittedSearch = submittedSearch,
                    detail = detail,
                    onOpenIllust = openIllust,
                    onOpenNovel = openNovel,
                    onOpenUser = onOpenUser,
                    onOpenSeries = onOpenSeries,
                )
                query.isNotBlank() -> SuggestionList(
                    suggestions = suggestions.map { it.name },
                    parsedLink = parsedLink,
                    numericId = if (parsedLink == null) parseNumericId(query) else null,
                    onOpenLink = { openLinkOrSearch(query) },
                    onOpenNovel = onOpenNovel,
                    onOpenIllust = onOpenIllust,
                    onOpenUser = onOpenUser,
                    onOpenSeries = onOpenSeries,
                    onPick = { viewModel.submitSearch(it) },
                )
                else -> IdlePanel(
                    hotTags = hotTags,
                    history = history,
                    viewModel = viewModel,
                    onOpenPixivision = onOpenPixivision,
                    onOpenUserRanking = onOpenUserRanking,
                    onOpenAiRanking = onOpenAiRanking,
                    onOpenEraRanking = onOpenEraRanking,
                    onOpenWallpaperRanking = onOpenWallpaperRanking,
                    onOpenReverseSearch = onOpenReverseSearch,
                )
            }
        }
    }

    if (showFilter) {
        FilterBottomSheet(
            filters = filters,
            type = type,
            hasQuery = query.isNotBlank() || hasSearched,
            toolOptions = toolOptions,
            genreOptions = genreOptions,
            langOptions = langOptions,
            isPremium = isPremium,
            onDismiss = { showFilter = false },
            onApply = {
                viewModel.applyFiltersAndSearch(it)
                showFilter = false
            },
        )
    }
}
