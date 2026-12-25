package com.pixiv.reader.core.network.model

import com.pixiv.api.model.ComicBanner
import com.pixiv.api.model.ComicEpisode
import com.pixiv.api.model.ComicEpisodeEntry
import com.pixiv.api.model.ComicWork
import com.pixiv.api.model.ComicWorkSummary
import com.pixiv.reader.core.common.model.ComicChapter
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.common.model.ComicLabel
import com.pixiv.reader.core.common.model.ComicPromotion
import com.pixiv.reader.core.common.model.ComicTile

fun ComicBanner.promotion() = ComicPromotion(id, url, imageUrl, width, height)

fun ComicWorkSummary.tile() = ComicTile(id, title, author, thumbnailImageUrl ?: mainImageUrl, storiesCount)

fun ComicWork.tile() = ComicTile(id, name, author, image?.thumbnail ?: coverUrl, storiesCount)

fun ComicEpisode.chapter() = ComicChapter(
    id, numberingTitle, subTitle, isReadable && salesType == "free", viewerPath,
)

fun ComicEpisodeEntry.chapterEntry() = ComicChapterEntry(state, episode?.chapter())

fun ComicWork.details() = ComicDetails(
    id, name, author, coverUrl.ifEmpty { image?.thumbnail }, storiesCount, likeCount,
    categories.orEmpty().filterNotNull().map { ComicLabel(it.name, it.color) },
    tags.orEmpty().filterNotNull().map { ComicLabel(it.name) }, description, firstEpisode?.chapter(),
)
