package com.pixiv.reader.shared

import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType

/** 浏览器深链与剪贴板提示遵循同一套路由。 */
fun PixivLink.destination(): Destination {
    val author = Creator(0, "")
    return when (type) {
        PixivLinkType.ILLUST -> Destination.Detail(Work(id, Kind.ILLUST, "", author))
        PixivLinkType.NOVEL -> Destination.Detail(Work(id, Kind.NOVEL, "", author))
        PixivLinkType.USER -> Destination.Detail(Work(id, Kind.USER, "", author.copy(id = id)))
        PixivLinkType.TAG -> Destination.Listing(Query(Feed.SEARCH, text = tag.orEmpty()))
        PixivLinkType.SERIES -> Destination.Listing(Query(Feed.SERIES, id = id))
        PixivLinkType.MANGA_SERIES -> Destination.Listing(Query(Feed.MANGA_SERIES, id = id))
    }
}

fun Destination?.sameTarget(other: Destination): Boolean = when {
    this is Destination.Detail && other is Destination.Detail -> work.key == other.work.key ||
        (work.isImage && other.work.isImage && work.id == other.work.id)
    this is Destination.Viewer && other is Destination.Detail -> other.work.isImage && work.id == other.work.id
    this is Destination.Reader && other is Destination.Detail -> source.isEmpty() && other.work.isNovel && id == other.work.id
    this is Destination.Listing && other is Destination.Listing -> query.feed == other.query.feed &&
        query.id == other.query.id && query.text == other.query.text
    else -> this == other
}
