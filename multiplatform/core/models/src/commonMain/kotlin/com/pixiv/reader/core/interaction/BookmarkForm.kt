package com.pixiv.reader.core.interaction

import kotlinx.coroutines.flow.StateFlow

enum class BatchOperation(val bookmark: Boolean?) {
    ADD(true), EDIT(true), REMOVE(false), DOWNLOAD(null),
}

data class BookmarkDraft(
    val privateOnly: Boolean,
    val tags: List<String> = emptyList(),
) {
    fun toggle(name: String) = copy(tags = if (name in tags) tags - name else tags + name)

    fun create(name: String): BookmarkDraft {
        val label = name.trim()
        return if (label.isBlank() || label in tags) this else copy(tags = tags + label)
    }
}

data class BookmarkEditState(
    val draft: BookmarkDraft,
    val ready: Boolean,
    val saving: Boolean = false,
    val revision: Long = 0L,
    val opening: Long = 0L,
)

interface BookmarkForm {
    val state: StateFlow<BookmarkEditState>
    val isOpen: StateFlow<Boolean>
    val allTags: StateFlow<List<String>>
    val tagsLoading: StateFlow<Boolean>
    val loadFailed: StateFlow<Boolean>
    fun setRestrict(privateOnly: Boolean)
    fun toggleTag(name: String)
    fun createTag(name: String)
    fun retry()
    fun close()
}
