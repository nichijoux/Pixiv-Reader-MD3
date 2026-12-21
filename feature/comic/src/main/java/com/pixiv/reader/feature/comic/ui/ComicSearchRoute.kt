package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import androidx.compose.ui.unit.dp
import com.pixiv.reader.feature.comic.R
import com.pixiv.reader.feature.comic.state.ComicSearchViewModel
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicSearchRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    viewModel: ComicSearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val items by viewModel.resultsPaged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.resultsPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.resultsPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.resultsPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.resultsPaged.error.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    // 输入框本地状态：回车/提交才真正发搜索。
    var input by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = { BackIconButton(onClick = onBack) },
                title = {
                    PixivTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = stringResource(R.string.comic_search_hint),
                        shape = AppShapes.pill,
                        showClear = true,
                        focusRequester = focusRequester,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                viewModel.search(input)
                            },
                        ),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                actions = {
                    TextButton(
                        onClick = {
                            keyboard?.hide()
                            viewModel.search(input)
                        },
                    ) { Text(stringResource(R.string.comic_search_action)) }
                },
            )
        },
        snackbarHost = {
            NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding())
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                query.isEmpty() -> EmptyBox(
                    text = stringResource(R.string.comic_search_empty_initial),
                )
                isLoading && items.isEmpty() -> LoadingBox()
                error != null && items.isEmpty() -> ErrorBox(
                    message = error,
                    onRetry = viewModel::retry,
                )
                items.isEmpty() -> EmptyBox(
                    text = stringResource(R.string.comic_search_empty),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.lg,
                        end = Spacing.lg,
                        bottom = Spacing.lg + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    items(items, key = { it.id }) { work ->
                        ComicWorkCard(
                            title = work.name.orEmpty(),
                            author = work.author.orEmpty(),
                            coverUrl = work.image?.thumbnail ?: work.coverUrl,
                            storiesCount = work.storiesCount,
                            onClick = { onOpenWork(work.id) },
                        )
                    }
                    loadMoreFooter(
                        hasMore = hasMore,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = viewModel::loadMore,
                        error = error,
                        key = "comic_search_more",
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

private const val SEARCH_GRID_COLUMNS = 3
