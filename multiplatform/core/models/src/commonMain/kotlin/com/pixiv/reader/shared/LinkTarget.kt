package com.pixiv.reader.shared

import com.pixiv.reader.core.common.parse.BookStep
import com.pixiv.reader.core.common.parse.bookStep
import com.pixiv.reader.core.common.parse.OpenTarget
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType

fun OpenTarget.destination(): Destination = when (this) {
    is OpenTarget.Reader -> Destination.Reader(id)
    OpenTarget.Downloads -> Destination.Downloads
    is PixivLink -> destination()
}
fun PixivLink.destination(): Destination {
    return when (type) {
        PixivLinkType.ILLUST -> detailPage(id, Kind.ILLUST)
        PixivLinkType.NOVEL -> detailPage(id, Kind.NOVEL)
        PixivLinkType.USER -> detailPage(id, Kind.USER)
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
    this is Destination.Listing && other is Destination.Detail ->
        other.work.kind == Kind.USER && query.id == other.work.id && query.artistList() != null
    this is Destination.Listing && other is Destination.Listing -> query.feed == other.query.feed &&
        query.id == other.query.id && query.text == other.query.text &&
        (query.feed != Feed.USER_WORKS || query.contentType == other.query.contentType)
    else -> this == other
}

fun Destination?.onlineBook(): OpenTarget? = when {
    this is Destination.Reader && source.isEmpty() -> OpenTarget.Reader(id)
    this is Destination.Detail && work.isNovel -> PixivLink(PixivLinkType.NOVEL, work.id)
    else -> null
}

// 本地阅读器可进入在线详情，但不能被在线换章替换或当作在线阅读的返回目标。
inline fun <T> Destination.followBook(
    current: OpenTarget?,
    previous: OpenTarget?,
    back: () -> T?,
    open: (replace: Boolean) -> T?,
): T? {
    val next = onlineBook() ?: return open(false)
    return when (bookStep(current, previous, next)) {
        BookStep.RETURN -> back()
        BookStep.REPLACE -> open(true)
        BookStep.STAY -> null
        BookStep.OPEN -> open(false)
    }
}
