package com.pixiv.reader.feature.user.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

internal class TypedItems<T>(
    private val scope: CoroutineScope,
    private val observe: (String) -> Flow<List<T>>,
) {
    private val states = mutableMapOf<String, StateFlow<List<T>>>()

    fun forType(type: String): StateFlow<List<T>> = states.getOrPut(type) {
        observe(type).stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }
}
