package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.common.model.avatar
import com.pixiv.reader.core.common.model.cardFields
import com.pixiv.reader.core.common.model.detailTagNames
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Novel
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work

private val lineBreak = Regex("(?i)<br\\s*/?>")
private val markup = Regex("<[^>]*>")

internal fun String?.plainText() = orEmpty().replace(lineBreak, "\n").replace(markup, "")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    .replace("&#39;", "'").replace("&amp;", "&")

internal fun User?.creator() = Creator(
    this?.id ?: 0, this?.name.orEmpty(), this?.profile_image_urls?.avatar(),
    this?.is_followed == true, this?.comment.plainText(),
)

internal fun User.work() = Work(id, Kind.USER, name.orEmpty(), creator(), profile_image_urls?.avatar(),
    caption = comment.plainText(), muted = is_access_blocking_user == true)

private fun ImageUrls.preview() = large ?: medium ?: original ?: best()

internal fun Illust.work(): Work {
    val kind = when (type) {
        "manga" -> Kind.MANGA
        "ugoira" -> Kind.UGOIRA
        else -> Kind.ILLUST
    }
    val card = cardFields()
    val multi = meta_pages.orEmpty().filterNotNull().mapNotNull { it.image_urls }
    val preview = multi.mapNotNull { it.preview() }.ifEmpty { listOfNotNull(image_urls?.preview()) }
    val files = multi.mapNotNull { it.original ?: it.preview() }.ifEmpty {
        listOfNotNull(meta_single_page?.original_image_url ?: image_urls?.original ?: image_urls?.preview())
    }
    return Work(
        id, kind, card.title, user.creator(), card.cover,
        width, height, caption.plainText(), card.tags,
        create_date.orEmpty(), preview, files, card.pageCount,
        favorites = card.bookmarks, views = total_view ?: 0, bookmarked = is_bookmarked == true,
        seriesId = series?.id, seriesTitle = series?.title, adult = isR18(),
        ai = card.isAi, muted = is_muted == true || visible == false,
        link = "https://www.pixiv.net/artworks/$id",
    )
}

internal fun Novel.work(): Work {
    val card = toCardData()
    return Work(
        id, Kind.NOVEL, card.title, user.creator(), image_urls?.medium ?: image_urls?.preview(),
        caption = caption.plainText(), tags = tags.detailTagNames(),
        date = card.publishDate.orEmpty(), pageCount = (page_count ?: 1).coerceAtLeast(1),
        wordCount = card.wordCount, favorites = card.favoriteCount, views = total_view ?: 0,
        bookmarked = card.isFavorite, seriesId = card.seriesId, seriesTitle = card.seriesTitle,
        adult = card.isR18, ai = card.isAi,
        muted = card.serverMuted || visible == false, link = "https://www.pixiv.net/novel/show.php?id=$id",
        cardTags = card.tags, cardCover = card.coverUrl, language = language,
    )
}
