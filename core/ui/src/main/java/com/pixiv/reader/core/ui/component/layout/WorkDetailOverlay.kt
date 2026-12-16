package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

class WorkDetailTarget internal constructor(val id: Long, val isNovel: Boolean)

@Stable
class WorkDetailState internal constructor(initial: WorkDetailTarget? = null) {
    var selected by mutableStateOf(initial)
        private set

    internal fun open(id: Long, isNovel: Boolean, paneEnabled: Boolean, openFullScreen: (Long) -> Unit) {
        if (id <= 0L) return
        if (paneEnabled) selected = WorkDetailTarget(id, isNovel) else openFullScreen(id)
    }

    fun close() {
        selected = null
    }

    fun closeIfMissing(visibleIds: Set<Long>) {
        val target = selected ?: return
        if (target.id !in visibleIds) close()
    }

    internal fun matches(id: Long, isNovel: Boolean): Boolean =
        selected?.let { it.id == id && it.isNovel == isNovel } == true

    internal companion object {
        val Saver = listSaver<WorkDetailState, Any>(
            save = { state -> state.selected?.let { listOf(it.id, it.isNovel) }.orEmpty() },
            restore = { values ->
                val id = values.getOrNull(0) as? Long
                val novel = values.getOrNull(1) as? Boolean
                if (id != null && id > 0L && novel != null) WorkDetailState(WorkDetailTarget(id, novel)) else null
            },
        )
    }
}

private val LocalWorkDetailState = compositionLocalOf<WorkDetailState?> { null }

@Composable
internal fun Modifier.workDetailSelection(id: Long, isNovel: Boolean, selectionMode: Boolean, shape: Shape): Modifier {
    if (selectionMode) return this
    val state = LocalWorkDetailState.current ?: return this
    val previewed by remember(state, id, isNovel) { derivedStateOf { state.matches(id, isNovel) } }
    return if (previewed) border(2.dp, MaterialTheme.colorScheme.primary, shape).semantics { selected = true }
    else this
}

@Composable
fun rememberWorkDetailState(vararg listKeys: Any?): WorkDetailState {
    // 只恢复同一导航条目、同一查询的选择。窗口重建沿用原 Store，切账号或新搜索不沿用。
    return key(LocalViewModelStoreOwner.current?.viewModelStore, listKeys.asList()) {
        rememberSaveable(saver = WorkDetailState.Saver) { WorkDetailState() }
    }
}

@Composable
fun WorkDetailOverlay(
    state: WorkDetailState,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    modifier: Modifier = Modifier,
    listContent: @Composable (openIllust: (Long) -> Unit, openNovel: (Long) -> Unit) -> Unit,
) {
    val selected = state.selected
    ListDetailOverlay(
        selected = selected,
        onClose = state::close,
        modifier = modifier,
        listContent = { listMax, paneEnabled ->
            AdaptiveContentBox(maxWidth = listMax) {
                CompositionLocalProvider(LocalWorkDetailState provides if (paneEnabled) state else null) {
                    listContent(
                        { state.open(it, false, paneEnabled, onOpenIllust) },
                        { state.open(it, true, paneEnabled, onOpenNovel) },
                    )
                }
            }
        },
        detailPane = {
            var last by remember { mutableStateOf(selected) }
            if (selected != null) last = selected
            // 退场期间保留内容。在右栏浏览过相关作品后，左侧重选同一卡片也要回到原作。
            last?.let { target -> key(target) { detailPane(target) } }
        },
    )
}
