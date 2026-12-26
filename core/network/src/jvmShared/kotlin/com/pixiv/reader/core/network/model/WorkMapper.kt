package com.pixiv.reader.core.network.model

import com.pixiv.reader.shared.cardWork
import com.pixiv.api.model.NovelSeriesDetail
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.previewIllusts
import com.pixiv.reader.core.common.model.squareCover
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

fun String?.plainText() = orEmpty().replace(lineBreak, "\n").replace(markup, "")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    .replace("&#39;", "'").replace("&amp;", "&")

fun User?.creator() = Creator(
    this?.id ?: 0, this?.name.orEmpty(), this?.profile_image_urls?.avatar(),
    this?.is_followed == true, this?.comment.plainText(),
)

fun User.work() = Work(id, Kind.USER, name.orEmpty(), creator(), profile_image_urls?.avatar(),
    caption = comment.plainText(), muted = is_access_blocking_user == true)

private fun ImageUrls.preview() = large ?: medium ?: original ?: best()

fun UserPreview.creatorWork(): Work? = user?.work()?.copy(
    muted = is_muted == true,
    date = illusts.orEmpty().firstOrNull()?.create_date.orEmpty(),
    previews = previewIllusts().map { item ->
        item.cardWork(ThumbImageQuality.MEDIUM).copy(cardCover = item.image_urls?.squareCover())
    },
)

// 只有详情携带原始富文本，列表快照和下载记录沿用旧投影。
fun Illust.detailWork() = work().copy(captionHtml = caption)
fun Novel.detailWork() = work().copy(captionHtml = caption)

fun Illust.work() = project(ThumbImageQuality.MEDIUM, includePages = true)

fun Illust.cardWork(quality: ThumbImageQuality) = project(quality, includePages = false)

private fun Illust.project(quality: ThumbImageQuality, includePages: Boolean): Work {
    val kind = when (type) {
        "manga" -> Kind.MANGA
        "ugoira" -> Kind.UGOIRA
        else -> Kind.ILLUST
    }
    val card = cardFields(quality)
    // 列表展示不展开所有原图。详情、历史和导出才需要保留完整页槽。
    val pages = if (includePages) toPages() else emptyList()
    val preview = if (pages.none { it.displayUrl != null }) emptyList() else pages.map { it.displayUrl.orEmpty() }
    return Work(
        id, kind, card.title, if (includePages) user.creator() else Creator(user?.id ?: 0, user?.name.orEmpty(), card.authorAvatar), card.cover,
        width, height, if (includePages) caption.plainText() else "", card.tags,
        create_date.orEmpty(), preview, pages.originalUrls(), card.pageCount,
        favorites = card.bookmarks, views = total_view ?: 0, bookmarked = is_bookmarked == true,
        seriesId = series?.id, seriesTitle = series?.title, adult = isR18(),
        ai = card.isAi, muted = is_muted == true || includePages && visible == false,
        link = if (includePages) "https://www.pixiv.net/artworks/$id" else null,
    )
}

fun Novel.work() = toCardData().cardWork(
    creator = user.creator(), image = image_urls?.medium ?: image_urls?.preview(),
    description = caption.plainText(), detailTags = tags.detailTagNames(),
    pages = (page_count ?: 1).coerceAtLeast(1), views = total_view ?: 0,
    hidden = visible == false, language = language,
)

fun WatchlistSeries.watchWork(novel: Boolean) = Work(
    id, Kind.SERIES, title.orEmpty(), user.creator(),
    date = last_published_content_datetime.orEmpty(), link = url,
    pageCount = published_content_count, novelSeries = novel, bookmarked = true,
    latestId = latest_content_id, muted = isMasked,
)

fun NovelSeriesDetail.seriesWork(seriesId: Long, novel: Boolean): Work {
    val text = caption?.takeIf(String::isNotBlank) ?: display_text.takeIf { novel }
    return Work(
        seriesId, Kind.SERIES, title.orEmpty(), user.creator(),
        caption = text.plainText(), captionHtml = text, novelSeries = novel,
        pageCount = if (novel) content_count else series_work_count, wordCount = total_character_count,
        concluded = is_concluded, bookmarked = watchlist_added == true,
    )
}
