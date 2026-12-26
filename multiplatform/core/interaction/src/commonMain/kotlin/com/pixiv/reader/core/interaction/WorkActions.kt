package com.pixiv.reader.core.interaction

suspend fun <V : Any> bookmarkUnknownIfAbsent(
    generation: () -> V?,
    isKnown: () -> Boolean,
    lookup: suspend () -> Boolean,
    markKnownBookmarked: () -> Unit,
    addBookmark: suspend () -> Unit,
) {
    val expected = generation() ?: return
    if (isKnown()) return
    val bookmarked = lookup()
    if (generation() != expected || isKnown()) return
    if (bookmarked) markKnownBookmarked() else addBookmark()
}
