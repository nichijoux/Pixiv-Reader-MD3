package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.interaction.BookmarkDraft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.core.interaction.BookmarkSession
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/** 快捷编辑独立于详情。切换目标后旧请求只能完成自己的写入，不能关闭后来打开的草稿。 */
class QuickBookmarks(
    private val scope: CoroutineScope,
    private val relations: WorkRelations,
    private val defaultPrivate: () -> Boolean,
    private val tags: suspend (Boolean, Boolean) -> List<String>,
    private val loadFailed: ((Throwable) -> Unit)? = null,
) {
    private val active = MutableStateFlow<BookmarkSession?>(null)
    val isOpen @Composable get() = active.collectAsState().value != null

    @Composable
    fun bookmarked(work: Work): Boolean {
        val marks by relations.marks.collectAsState()
        return marks[work.blockKey]?.enabled ?: work.bookmarked
    }

    fun toggle(work: Work, failed: (Throwable) -> Unit) {
        if (relations.marks.value[work.blockKey]?.busy == true) return
        val checked = relations.known(work) ?: work.bookmarked
        relations.launchWrite(scope, failed) {
            relations.save(work, !checked, BookmarkDraft(defaultPrivate())).getOrThrow()
        }
    }

    fun open(work: Work, initial: Boolean) {
        if (work.id <= 0L || !work.isNovel && !work.isImage) return
        close()
        lateinit var editor: BookmarkSession
        editor = relations.editor(scope, { work }, defaultPrivate, { tags(work.isNovel, it) }) { error ->
            if (active.value === editor) loadFailed?.invoke(error)
        }
        active.value = editor
        editor.bind(relations.known(work) ?: initial)
        if (active.value === editor) editor.open()
    }

    fun close() {
        val editor = active.value
        active.value = null
        editor?.dispose()
    }

    @Composable
    fun Sheet(
        onFailure: (Throwable) -> Unit,
        onSaved: () -> Unit = {},
        onDismiss: () -> Unit = {},
    ) {
        val selected by active.collectAsState()
        val editor = selected ?: return
        BookmarkEditSheet(editor, onDismiss = {
            if (!editor.state.value.saving && active.value === editor) {
                close()
                onDismiss()
            }
        }) {
            if (editor.state.value.saving || active.value !== editor) return@BookmarkEditSheet
            relations.launchWrite(scope, { if (active.value === editor) onFailure(it) }) {
                editor.save().getOrThrow()
                if (active.value === editor) {
                    close()
                    onSaved()
                    onDismiss()
                }
            }
        }
    }
}
