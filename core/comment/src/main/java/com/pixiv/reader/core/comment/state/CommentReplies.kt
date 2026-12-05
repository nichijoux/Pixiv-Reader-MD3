package com.pixiv.reader.core.comment.state

import com.pixiv.api.model.Comment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CommentReplies(private val scope: CoroutineScope) {
    private val _items = MutableStateFlow<Map<Long, List<Comment>>>(emptyMap())
    val items = _items.asStateFlow()
    private val _loading = MutableStateFlow<Set<Long>>(emptySet())
    val loading = _loading.asStateFlow()
    private val _failed = MutableStateFlow<Set<Long>>(emptySet())
    val failed = _failed.asStateFlow()
    private val requests = mutableMapOf<Long, Long>()
    private var version = 0L

    fun clear() {
        requests.clear()
        _items.value = emptyMap()
        _loading.value = emptySet()
        _failed.value = emptySet()
    }

    fun invalidate(parentId: Long) {
        requests.remove(parentId)
        _items.value -= parentId
        _loading.value -= parentId
        _failed.value -= parentId
    }

    fun load(parentId: Long, fetch: suspend () -> List<Comment>) {
        if (parentId in _items.value || parentId in _loading.value || parentId in _failed.value) return
        val token = ++version
        requests[parentId] = token
        _loading.value += parentId
        scope.launch {
            try {
                val comments = fetch()
                if (requests[parentId] == token) _items.value += parentId to comments
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (requests[parentId] == token) _failed.value += parentId
            } finally {
                // 刷新或切换作品后，旧请求不得写回，也不能清除新请求的 loading。
                if (requests[parentId] == token) {
                    requests.remove(parentId)
                    _loading.value -= parentId
                }
            }
        }
    }
}
