package com.pixiv.reader.core.comment.ui

internal class CommentPagingGate(private val maxAutoPages: Int = 10) {
    private var requestedCount = -1
    private var visibleCount = -1
    private var autoPages = 0

    fun shouldLoad(
        nearEnd: Boolean,
        loading: Boolean,
        loadingMore: Boolean,
        hasMore: Boolean,
        error: String?,
        rawCount: Int,
        shownCount: Int,
    ): Boolean {
        if (loading || rawCount < requestedCount) {
            requestedCount = -1
            visibleCount = -1
            autoPages = 0
        }
        if (!nearEnd || shownCount > visibleCount) autoPages = 0
        if (!nearEnd || loading || loadingMore || !hasMore || error != null ||
            rawCount <= requestedCount || autoPages >= maxAutoPages
        ) return false
        requestedCount = rawCount
        visibleCount = shownCount
        autoPages++
        return true
    }

    fun onManualLoad(rawCount: Int, shownCount: Int) {
        requestedCount = rawCount
        visibleCount = shownCount
        autoPages = 0
    }
}
