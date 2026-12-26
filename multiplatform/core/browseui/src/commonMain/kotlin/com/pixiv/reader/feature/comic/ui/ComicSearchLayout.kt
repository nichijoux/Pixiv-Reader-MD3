package com.pixiv.reader.feature.comic.ui

import com.pixiv.reader.feature.comic.state.ComicSearch
import androidx.compose.runtime.collectAsState
import com.pixiv.reader.core.ui.component.list.asPage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicSearchLayout(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    controller: ComicSearch,
    snackbarHost: @Composable () -> Unit = {},
) {
    val query by controller.query.collectAsState()
    val page by controller.state.collectAsState()
    val (items, isLoading, isLoadingMore, hasMore, error) = page.asPage(
        errorLabel = stringResource(Res.string.load_more_failed_retry),
    )
    var input by rememberSaveable { mutableStateOf(query) }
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
                        placeholder = stringResource(Res.string.comic_search_hint),
                        shape = AppShapes.pill,
                        showClear = true,
                        focusRequester = focusRequester,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                controller.search(input)
                            },
                        ),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
                },
                actions = {
                    TextButton(
                        onClick = {
                            keyboard?.hide()
                            controller.search(input)
                        },
                    ) { Text(stringResource(Res.string.comic_search_action)) }
                },
            )
        },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                query.isEmpty() -> EmptyBox(
                    text = stringResource(Res.string.comic_search_empty_initial),
                )
                isLoading && items.isEmpty() -> LoadingBox()
                error != null && items.isEmpty() -> ErrorBox(
                    message = stringResource(Res.string.comic_load_failed),
                    onRetry = controller::retry,
                )
                items.isEmpty() -> EmptyBox(
                    text = stringResource(Res.string.comic_search_empty),
                    actionLabel = if (hasMore) stringResource(Res.string.load_more) else null,
                    onAction = if (hasMore) controller::more else null,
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
                            title = work.title.orEmpty(),
                            author = work.author.orEmpty(),
                            coverUrl = work.cover,
                            storiesCount = work.storiesCount,
                            onClick = { onOpenWork(work.id) },
                        )
                    }
                    loadMoreFooter(
                        hasMore = hasMore,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = controller::more,
                        error = error,
                        key = "comic_search_more",
                    )
                }
            }
        }
    }
}
