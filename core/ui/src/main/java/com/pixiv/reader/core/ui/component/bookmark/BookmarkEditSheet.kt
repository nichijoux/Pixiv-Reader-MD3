package com.pixiv.reader.core.ui.component.bookmark

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkTag
import com.pixiv.reader.core.network.favorite.BookmarkEditor

/** 直接绑定 [BookmarkEditor] 的便捷重载，省去调用方重复采集 6 条流与转发回调。 */
@Composable
fun BookmarkEditSheet(
    editor: BookmarkEditor,
    saving: Boolean,
    onConfirm: () -> Unit,
) {
    val open by editor.isOpen.collectAsStateWithLifecycle()
    val restrict by editor.restrict.collectAsStateWithLifecycle()
    val savedTags by editor.savedTags.collectAsStateWithLifecycle()
    val allTags by editor.allTags.collectAsStateWithLifecycle()
    val tagsLoading by editor.tagsLoading.collectAsStateWithLifecycle()
    BookmarkEditSheet(
        visible = open,
        restrict = restrict,
        savedTags = savedTags,
        allTags = allTags,
        tagsLoading = tagsLoading,
        saving = saving,
        onDismiss = editor::close,
        onRestrictChange = editor::setRestrict,
        onToggleTag = editor::toggleTag,
        onCreateTag = editor::createTag,
        onConfirm = onConfirm,
    )
}

/** 收藏编辑弹层（[visible] 为 false 时内部跳过组合，调用方可常驻挂载）。 */
@Composable
fun BookmarkEditSheet(
    visible: Boolean,
    restrict: String,
    savedTags: List<String>,
    allTags: List<BookmarkTag>,
    tagsLoading: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onRestrictChange: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onCreateTag: (String) -> Unit,
    onConfirm: () -> Unit,
    warningHint: String? = null,
) {
    BookmarkEditorLayout(
        visible = visible,
        privateOnly = restrict == PixivConstants.RESTRICT_PRIVATE,
        savedTags = savedTags,
        allTags = allTags.map { it.name },
        tagsLoading = tagsLoading,
        saving = saving,
        onDismiss = onDismiss,
        onRestrictChange = { onRestrictChange(if (it) PixivConstants.RESTRICT_PRIVATE else PixivConstants.RESTRICT_PUBLIC) },
        onToggleTag = onToggleTag,
        onCreateTag = onCreateTag,
        onConfirm = onConfirm,
        warningHint = warningHint,
    )
}
