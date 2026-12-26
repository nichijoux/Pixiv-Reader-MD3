package com.pixiv.reader.core.network.ugoira

sealed interface UgoiraState<out T> {
    data object Idle : UgoiraState<Nothing>

    data class Loading(val progress: Float = 0f) : UgoiraState<Nothing>

    data class Ready<T>(val value: T) : UgoiraState<T>

    data object Failed : UgoiraState<Nothing>
}
