package com.pixiv.reader.core.network.search

data class SourceResults(val matches: List<SauceNaoMatch>, val remaining: Int?)

class SourceSearchException(val status: Int) : Exception() {
    companion object {
        const val EMPTY_IMAGE = -100
    }
}

data class SauceNaoMatch(
    val similarity: Double,
    val thumbnailUrl: String?,
    val indexName: String,
    val title: String?,
    val authorName: String?,
    val pixivId: Long?,
    val memberId: Long?,
    val externalUrls: List<String>,
)
