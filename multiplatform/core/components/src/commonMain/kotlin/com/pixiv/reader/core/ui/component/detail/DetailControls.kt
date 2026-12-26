package com.pixiv.reader.core.ui.component.detail

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.ui.component.layout.DetailCommentsTransition

class DetailControls(
    val bookmarked: Boolean,
    val bookmarking: Boolean,
    val privateOnly: Boolean,
    val followed: Boolean,
    val following: Boolean,
    val watch: ToggleUiState,
    val bookmark: () -> Unit,
    val edit: () -> Unit,
    val follow: () -> Unit,
    val toggleWatch: () -> Unit,
)

@Composable
fun rememberDetailSeed(key: String): HeroSeed? {
    val seed = remember(key) { HeroSeedStore.consume(key) }
    DisposableEffect(key) { onDispose { HeroSeedStore.clear(key) } }
    return seed
}

@Composable
fun DetailWithComments(
    workKey: String,
    openComments: () -> Unit,
    comments: (@Composable (() -> Unit) -> Unit)?,
    content: @Composable (showComments: () -> Unit) -> Unit,
) {
    if (comments == null) {
        content(openComments)
        return
    }
    var showing by remember(workKey) { mutableStateOf(false) }
    DetailCommentsTransition(showing, { showing = false }, comments) {
        content {
            openComments()
            showing = true
        }
    }
}
