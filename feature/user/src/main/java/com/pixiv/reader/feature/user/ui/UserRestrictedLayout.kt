package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

@Composable
internal fun UserRestrictedLayout(
    @StringRes titleRes: UiStringId,
    onBack: () -> Unit,
    isSelf: Boolean,
    restrict: String,
    onSelect: (String) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(titleRes),
                onBack = onBack,
                singleLineOverflow = TextOverflow.Ellipsis,
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (isSelf) {
                    PillSegmentedRow(
                        options = listOf(
                            "public" to R.string.user_restrict_public,
                            "private" to R.string.user_restrict_private,
                        ),
                        selected = restrict,
                        onSelect = onSelect,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    )
                }
                content()
            }
        }
    }
}
