package com.pixiv.reader.core.network.search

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
