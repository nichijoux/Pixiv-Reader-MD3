package com.pixiv.reader.core.ranking.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentTitle
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankingTopBar(
    title: String,
    onBack: () -> Unit,
    selectedDate: String?,
    onSelectDate: (String?) -> Unit,
    filters: @Composable () -> Unit = {},
) {
    TopAppBar(
        modifier = Modifier.heroReturnChrome(),
        title = { AdaptiveContentTitle(title) },
        navigationIcon = { BackIconButton(onClick = onBack) },
        actions = {
            filters()
            RankingDatePickerButton(selectedDate, onSelectDate)
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
fun RankingScaffold(
    title: String,
    onBack: () -> Unit,
    selectedDate: String?,
    onSelectDate: (String?) -> Unit,
    onOpenWork: (Long) -> Unit,
    notifications: @Composable (Modifier) -> Unit,
    novel: Boolean = false,
    filters: @Composable () -> Unit = {},
    detailPane: @Composable (Long?) -> Unit,
    content: @Composable (paneEnabled: Boolean, open: (Long) -> Unit) -> Unit,
) {
    val pane = rememberWorkDetailState(novel, selectedDate)
    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
        topBar = {
            RankingTopBar(title, detailPaneBackAction(pane.selected, onBack), selectedDate, onSelectDate, filters)
        },
        snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
        listContent = { paneEnabled ->
            content(paneEnabled) { id ->
                pane.open(id, novel, paneEnabled, onOpenWork)
            }
        },
        detailPane = { pane.Content { detailPane(it.id) } },
    )
}
