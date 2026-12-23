package com.pixiv.reader.feature.discover.state

sealed interface ReverseSearchError {
    data object RateLimited : ReverseSearchError
    data object InvalidApiKey : ReverseSearchError
    data object EmptyImage : ReverseSearchError
    data class Generic(val detail: String) : ReverseSearchError
}
