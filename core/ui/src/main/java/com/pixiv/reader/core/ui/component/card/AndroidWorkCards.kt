package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.core.ui.component.actions.LocalCardBlockRules
import com.pixiv.reader.shared.Kind
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.shared.cardWork
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.image.UgoiraPlayback
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.core.ui.component.actions.CardPayload
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.model.cardWork
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.actions.cardPayload
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import com.pixiv.reader.shared.Work
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost

@Composable
fun userCards(
    pages: PageActions,
    unknownAuthor: String? = null,
    untitled: String? = null,
) = androidCards(pages, { it.work.id }, UserEntry::image) { entry, quality ->
    val work = entry.work
    val image = entry.image
    when {
        image != null -> image.cardWork(quality)
        unknownAuthor != null && work.kind == Kind.USER && work.creator.name.isEmpty() ->
            work.copy(creator = work.creator.copy(name = unknownAuthor))
        untitled != null && work.isNovel && work.title.isEmpty() -> work.copy(title = untitled)
        else -> work
    }
}

@Composable
fun illustCards(pages: PageActions, loader: UgoiraLoader? = null) =
    androidCards(pages, Illust::id, { it }, loader) { image, quality -> image.cardWork(quality) }

@Composable
fun novelCards(pages: PageActions) = androidCards(pages, Novel::id) { book, _ -> book.toCardData().cardWork() }

@Composable
private fun <T> androidCards(
    pages: PageActions,
    idOf: (T) -> Long,
    image: ((T) -> Illust?)? = null,
    loader: UgoiraLoader? = null,
    project: (T, ThumbImageQuality) -> Work,
): WorkCards<T, CardPayload> {
    val host = LocalCardActionsHost.current
    val blocks = LocalCardBlockRules.current
    val quality = LocalIllustDisplayConfig.current.thumbQuality
    val locale = LocalLocale.current.platformLocale
    return remember(pages, host, blocks, quality, locale, idOf, image, loader, project) {
        WorkCards<T, CardPayload>(
            pages, host, display = { row -> remember(row, quality, project) { project(row, quality) } },
            payload = { row, work -> work.cardPayload(image?.invoke(row)) },
            id = idOf, animated = { image?.invoke(it)?.isGif() == true },
            count = { formatCount(it.toLong(), locale) }, downloadLinks = false,
            characters = { formatCountForNovel(it) }, bookCount = { formatCountForNovel(it) },
            browse = image?.let { source ->
                { rows, id -> IllustBrowseSessionStore.publish(rows.mapNotNull(source), id, blocks) }
            },
            animation = if (loader == null) null else { row ->
                val item = image?.invoke(row)
                if (item == null || !item.isGif()) null else {
                    { size -> UgoiraPlayback(loader, item.id, Modifier.matchParentSize(), size, card = true) }
                }
            },
        )
    }
}
