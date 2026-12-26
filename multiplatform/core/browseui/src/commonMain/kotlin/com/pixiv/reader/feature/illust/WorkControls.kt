package com.pixiv.reader.feature.illust

import kotlinx.coroutines.CoroutineScope
import com.pixiv.reader.core.interaction.RelationControls
import androidx.compose.runtime.*
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.bookmarkWork
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

/** 每次换作品换一份绑定。后台写入仍按作品回填，旧页的提示和弹窗不能跟随右栏切换。 */
class WorkControls(
    private val actions: RelationControls,
    private val defaultPrivate: () -> Boolean,
    tags: suspend (novel: Boolean, privateOnly: Boolean) -> List<String>,
    editorPrivate: () -> Boolean = defaultPrivate,
    private val scope: CoroutineScope = actions.scope,
) {
    private val relations = actions.relations
    private val target = MutableStateFlow<Work?>(null)
    private val empty = bookmarkWork(0, false)
    private var bound: Boolean? = null
    val editor = relations.editor(
        scope, work = { target.value ?: empty }, defaultPrivate = editorPrivate,
        tags = { tags(target.value?.isNovel == true, it) },
    )

    init {
        editor.observeConfirmedEdits()
        scope.launch {
            combine(target, relations.marks) { work, rows ->
                val mark = work?.let { rows[it.blockKey] }
                work?.blockKey to if (mark?.busy == true) null else mark?.enabled ?: work?.bookmarked
            }.distinctUntilChanged().collect { (key, enabled) ->
                if (enabled != null && enabled != bound && key == target.value?.blockKey) {
                    bound = enabled
                    editor.bind(enabled)
                }
            }
        }
    }

    fun bind(work: Work?) {
        val previous = target.value
        if (work?.blockKey != previous?.blockKey) {
            editor.close()
            bound = work?.let { relations.known(it) ?: it.bookmarked }
            target.value = work
            editor.bind(bound == true)
        } else {
            target.value = work
        }
    }

    private fun submit(work: Work, message: StringResource?, action: suspend () -> Result<Unit>) {
        if (target.value !== work) return
        actions.submit(current = { target.value === work }) {
            action().getOrThrow()
            if (message != null && target.value === work) actions.success(message)
        }
    }

    @Composable
    fun Editor() {
        BookmarkEditSheet(editor) {
            val work = target.value ?: return@BookmarkEditSheet
            if (!editor.state.value.saving) submit(work, Res.string.core_msg_bookmark_updated) {
                editor.save().onSuccess { if (target.value === work) editor.close() }
            }
        }
    }

    @Composable
    fun controls(initialWatch: Boolean = false): DetailControls {
        val targetWork by target.collectAsState()
        val work = targetWork ?: empty
        val marks by relations.marks.collectAsState()
        val mark = marks[work.blockKey]
        val enabled = mark?.enabled ?: work.bookmarked
        val privacy by editor.committedPrivate.collectAsState()
        val author = work.creator
        val follow = actions.followState(author)
        val watch = actions.watchState(work.seriesId, work.isNovel, initialWatch)
        return DetailControls(
            enabled, mark?.busy == true, enabled && (mark?.privateOnly ?: privacy),
            follow.isOn, !actions.canFollow(author), watch,
            bookmark = {
                if (mark?.busy != true) {
                    val notice = when {
                        !work.isNovel -> null
                        enabled -> Res.string.core_msg_unbookmarked
                        else -> Res.string.core_msg_bookmarked
                    }
                    submit(work, notice) { relations.save(work, !enabled, BookmarkDraft(defaultPrivate())) }
                }
            },
            edit = editor::open,
            follow = { actions.follow(author, current = { target.value === work }) },
            toggleWatch = {
                work.seriesId?.let { actions.watch(it, work.isNovel, !watch.isOn, current = { target.value === work }) }
            },
        )
    }
}
