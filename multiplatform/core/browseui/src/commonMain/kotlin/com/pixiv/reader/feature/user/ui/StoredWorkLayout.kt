package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun StoredWorkLayout(
    title: String,
    onBack: () -> Unit,
    canClear: Boolean,
    onClear: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            BackTopAppBar(title = title, onBack = onBack) {
                if (canClear) {
                    TopBarClearButton(
                        text = stringResource(Res.string.user_action_clear),
                        onClick = onClear,
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        content(Modifier.padding(padding).consumeWindowInsets(padding))
    }
}
