package com.pixiv.reader.core.common

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Content<T>(val data: T) : LoadState<T>

    data class Error(val message: String? = null) : LoadState<Nothing>
}

inline fun <T, R> LoadState<T>.mapContent(transform: (T) -> R): LoadState<R> = when (this) {
    is LoadState.Content -> LoadState.Content(transform(data))
    is LoadState.Error -> this
    LoadState.Loading -> LoadState.Loading
}
