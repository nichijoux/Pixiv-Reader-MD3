package com.pixiv.reader.core.ui.component.bookmark

import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.network.favorite.BookmarkEditor

@Composable
fun BookmarkEditSheet(
    editor: BookmarkEditor,
    saving: Boolean,
    onConfirm: () -> Unit,
) {
    val open by editor.isOpen.collectAsStateWithLifecycle()
    if (!open) return
    val state by editor.state.collectAsStateWithLifecycle()
    val allTags by editor.allTags.collectAsStateWithLifecycle()
    val tagsLoading by editor.tagsLoading.collectAsStateWithLifecycle()
    val failed by editor.loadFailed.collectAsStateWithLifecycle()
    if (failed) {
        ConfirmDialog(
            title = stringResource(R.string.bookmark_edit_title),
            confirmText = stringResource(R.string.detail_load_retry),
            onConfirm = editor::retry,
            onDismiss = editor::close,
            variant = ConfirmDialogVariant.WARNING,
        )
        return
    }
    key(editor, state.opening) {
        BookmarkEditorLayout(
            visible = true,
            privateOnly = state.draft.privateOnly,
            savedTags = state.draft.tags,
            allTags = (allTags.mapNotNull { it.name } + state.draft.tags).distinct(),
            tagsLoading = tagsLoading || !state.ready,
            saving = saving || state.saving || !state.ready,
            onDismiss = editor::close,
            onRestrictChange = editor::setRestrict,
            onToggleTag = editor::toggleTag,
            onCreateTag = editor::createTag,
            onConfirm = onConfirm,
        )
    }
}
