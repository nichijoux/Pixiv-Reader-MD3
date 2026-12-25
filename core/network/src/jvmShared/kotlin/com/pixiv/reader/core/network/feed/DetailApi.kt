package com.pixiv.reader.core.network.feed

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.network.AppApi

suspend fun AppApi.artworkDetail(id: Long): Illust? {
    require(id > 0)
    return getIllust(id).illust?.takeIf { it.id == id && it.visible != false }
}

suspend fun AppApi.novelDetail(id: Long): Novel? {
    require(id > 0)
    return getNovel(id).novel?.takeIf { it.id == id && it.visible != false }
}

suspend fun AppApi.relatedArtwork(id: Long, cursor: String? = null): Pageable<Illust> {
    require(id > 0)
    val page = if (cursor == null) getRelatedIllusts(id) else {
        val next = pageAddress(cursor)
        require(next.encodedPath == "/v2/illust/related" &&
            next.queryParameterValues("illust_id").all { it?.toLongOrNull() == id })
        getNextIllusts(cursor)
    }
    return page.projectItems { item ->
        item.takeIf { it.id > 0 && it.id != id && it.visible != false && it.is_muted != true }
    }
}
