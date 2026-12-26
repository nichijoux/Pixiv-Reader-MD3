package com.pixiv.reader.core.ranking.ui

import com.pixiv.reader.core.ui.component.layout.PaneSelection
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
fun <P : Any> RankingScaffold(
    title: String,
    onBack: () -> Unit,
    selectedDate: String?,
    onSelectDate: (String?) -> Unit,
    pane: PaneSelection<P>,
    notifications: @Composable (Modifier) -> Unit,
    filters: @Composable () -> Unit = {},
    detailPane: @Composable (P) -> Unit,
    content: @Composable (paneEnabled: Boolean) -> Unit,
) {
    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
        topBar = {
            RankingTopBar(title, detailPaneBackAction(pane.selected, onBack), selectedDate, onSelectDate, filters)
        },
        snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
        listContent = content,
        detailPane = { pane.Content(detailPane) },
    )
}
