package com.pixiv.reader.feature.user.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

class TypedItems<T>(
    private val scope: CoroutineScope,
    private val observe: (String) -> Flow<List<T>>,
) {
    private val states = mutableMapOf<String, StateFlow<List<T>>>()

    fun forType(type: String): StateFlow<List<T>> = states.getOrPut(type) {
        val source = observe(type)
        if (source is StateFlow) source else source.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }
}

// 恢复选中项时不能把首个 DAO 结果之前的空列表误判为删除；历史置顶会换行号，只比较作品 ID。
suspend fun <T> StateFlow<List<T>>.awaitRemovalOf(id: Long, targetId: (T) -> Long) {
    dropWhile { it.isEmpty() }.first { rows -> rows.none { targetId(it) == id } }
}
