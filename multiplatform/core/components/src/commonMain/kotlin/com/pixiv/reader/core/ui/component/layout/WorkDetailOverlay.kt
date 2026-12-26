package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Destination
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
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class WorkPaneKind { ILLUST, NOVEL, SERIES }

class WorkDetailTarget internal constructor(val id: Long, val kind: WorkPaneKind) {
    constructor(work: Work, kind: WorkPaneKind) : this(work.id, kind)
    val isNovel get() = kind == WorkPaneKind.NOVEL
}

// 列表点击开一条新的右栏浏览记录，详情内互跳才入栈。尺寸变化只改变布局，不改变记录。
@Stable
open class PaneSelection<T : Any>(
    initial: List<T> = emptyList(),
    private val same: (T, T) -> Boolean = { a, b -> a == b },
) {
    internal var entries by mutableStateOf(initial, referentialEqualityPolicy())
        private set
    val selected get() = entries.lastOrNull()

    fun open(item: T, enabled: Boolean, openFullScreen: (T) -> Unit) {
        if (enabled) replace(item) else openFullScreen(item)
    }

    fun openWork(
        work: Work,
        dual: Boolean,
        pages: PageActions,
        previewSeries: Boolean = false,
        preview: (Work, WorkPaneKind) -> T,
    ) {
        val kind = when {
            work.isImage -> WorkPaneKind.ILLUST
            work.isNovel -> WorkPaneKind.NOVEL
            work.kind == Kind.SERIES && work.novelSeries && previewSeries -> WorkPaneKind.SERIES
            else -> null
        }
        when {
            dual && kind != null -> replace(preview(work, kind))
            work.kind == Kind.SERIES && work.novelSeries -> pages.openSeries(work.id)
            work.kind == Kind.SERIES -> pages.openMangaSeries(work.id)
            work.kind == Kind.COMIC -> pages.openComicWork(work.id)
            else -> pages.navigate(Destination.Detail(work))
        }
    }

    fun replace(item: T) {
        entries = listOf(item)
    }

    fun push(item: T) {
        if (selected?.let { same(it, item) } != true) entries = entries + item
    }

    fun back() {
        if (entries.isNotEmpty()) entries = entries.dropLast(1)
    }

    fun close() {
        entries = emptyList()
    }

    // 仅在详情的 AnimatedVisibility 作用域内调用，滑出期间保留最后一帧的内容。
    @Composable
    fun Content(body: @Composable (T) -> Unit) {
        val target = selected
        var last by remember(this) { mutableStateOf(target, referentialEqualityPolicy()) }
        if (target != null) last = target
        last?.let { item -> key(item) { body(item) } }
    }
}

@Stable
class WorkDetailState internal constructor(initial: List<WorkDetailTarget> = emptyList()) :
    PaneSelection<WorkDetailTarget>(initial, { a, b -> a.id == b.id && a.kind == b.kind }) {
    fun open(id: Long, kind: WorkPaneKind, paneEnabled: Boolean, openFullScreen: (Long) -> Unit) {
        if (id > 0) open(WorkDetailTarget(id, kind), paneEnabled) { openFullScreen(it.id) }
    }

    internal fun open(id: Long, isNovel: Boolean, paneEnabled: Boolean, openFullScreen: (Long) -> Unit) =
        open(id, if (isNovel) WorkPaneKind.NOVEL else WorkPaneKind.ILLUST, paneEnabled, openFullScreen)

    fun push(id: Long, kind: WorkPaneKind) {
        if (id > 0) push(WorkDetailTarget(id, kind))
    }

    fun closeIfMissing(visibleIds: Set<Long>) {
        val target = selected ?: return
        if (target.id !in visibleIds) close()
    }

    internal fun matches(id: Long, isNovel: Boolean): Boolean =
        selected?.let { it.id == id && it.kind != WorkPaneKind.SERIES && it.isNovel == isNovel } == true

    internal companion object {
        val Saver = listSaver<WorkDetailState, Any>(
            // 旧版单选存为 ID 和布尔值，新版追加同结构的前序项，系列单独标记。
            save = { state -> state.entries.flatMap { listOf(it.id, if (it.kind == WorkPaneKind.SERIES) "S" else it.isNovel) } },
            restore = restore@{ values ->
                if (values.isEmpty() || values.size % 2 != 0) return@restore null
                WorkDetailState(values.chunked(2).map { pair ->
                    val id = (pair[0] as? Long)?.takeIf { it > 0L } ?: return@restore null
                    val kind = when (pair[1]) {
                        true -> WorkPaneKind.NOVEL
                        false -> WorkPaneKind.ILLUST
                        "S" -> WorkPaneKind.SERIES
                        else -> return@restore null
                    }
                    WorkDetailTarget(id, kind)
                })
            },
        )
    }
}

private val LocalWorkDetailState = compositionLocalOf<WorkDetailState?> { null }

@Composable
fun Modifier.workDetailSelection(id: Long, isNovel: Boolean, selectionMode: Boolean, shape: Shape): Modifier {
    if (selectionMode) return this
    val state = LocalWorkDetailState.current ?: return this
    val previewed by remember(state, id, isNovel) { derivedStateOf { state.matches(id, isNovel) } }
    return if (previewed) border(2.dp, MaterialTheme.colorScheme.primary, shape).semantics { selected = true }
    else this
}

@Composable
internal expect fun workDetailOwner(): Any?

@Composable
fun rememberWorkDetailState(vararg listKeys: Any?): WorkDetailState {
    // 只恢复同一导航条目、同一查询的选择。窗口重建沿用原导航作用域，切账号或新搜索不沿用。
    return key(workDetailOwner(), listKeys.asList()) {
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
    state.Overlay(modifier, detailPane) { enabled ->
        listContent(
            { state.open(it, false, enabled, onOpenIllust) },
            { state.open(it, true, enabled, onOpenNovel) },
        )
    }
}

@Composable
fun <T : Any> PaneSelection<T>.Overlay(
    modifier: Modifier,
    detail: @Composable (T) -> Unit,
    list: @Composable (paneEnabled: Boolean) -> Unit,
) {
    ListDetailOverlay(
        selected = selected,
        onClose = ::close,
        modifier = modifier,
        listContent = { listMax, enabled ->
            AdaptiveContentBox(maxWidth = listMax) {
                val highlight = if (enabled) this@Overlay as? WorkDetailState else null
                CompositionLocalProvider(LocalWorkDetailState provides highlight) { list(enabled) }
            }
        },
        detailPane = { Content(detail) },
    )
}
