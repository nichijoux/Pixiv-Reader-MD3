package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.CreatorCard
import com.pixiv.reader.core.ui.component.actions.EntryCard
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.chooseCover
import com.pixiv.reader.core.ui.component.card.*
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*

@Composable
fun DownloadWorkCard(
    entry: Download,
    status: DownloadBadge,
    formatBadge: (@Composable () -> Unit)?,
    onOpen: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    FeedCard(
        entry.work, prefs, selected = false, toggle = null, open = { onOpen() }, localOnly = true,
        downloaded = entry.takeIf { it.state == "done" && it.key.format == "original" },
        downloadStatus = status, formatBadge = formatBadge,
    )
}

@Composable
internal fun FeedCard(
    work: Work,
    prefs: Preferences,
    selected: Boolean,
    toggle: (() -> Unit)?,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
    stored: Boolean = false,
    localOnly: Boolean = false,
    rank: Int? = null,
    following: Boolean = false,
    downloaded: Download? = null,
    downloadStatus: DownloadBadge = DownloadBadge.None,
    formatBadge: (@Composable () -> Unit)? = null,
    favorite: ((Boolean) -> Unit)? = null,
) {
    val app = LocalApp.current
    val item = app.shown(work)
    val cards = LocalCards.current
    val author = item.creator
    val openAuthor = {
        if (author.id > 0) app.navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
    }
    when {
        item.kind == Kind.USER -> cards.CreatorCard(
            remember(item, prefs) { item.creatorProfile { it.allowedBy(prefs) } }, { open(item) },
        )
        item.kind == Kind.SERIES -> SeriesCardLayout(
            resources = pixivCardResources, data = item.seriesCard(), formatCharacters = app.actions::novelCount,
            onClick = { open(item) }, onOpenAuthor = openAuthor,
        )
        item.isImage || item.isNovel -> cards.EntryCard(
            item, { item }, app, { open(item) }, app.actions::count, modifier, selected, toggle, favorite,
            unknown = if (stored) ({ app.bookmarkStored(item, app.library.preferences.value.privateFavorites) }) else null,
            onAuthor = openAuthor, rank = rank, following = following, localOnly = localOnly,
            blocked = item.blockKey in prefs.blockedWorks || localOnly && !item.allowedBy(prefs),
            coverUrl = LocalIllustDisplayConfig.current.thumbQuality.chooseCover(item.cover, item.pages.firstOrNull()),
            download = downloadStatus, badge = formatBadge, context = { contextMenu(true, it) },
            cover = if (downloaded == null) null else { image ->
                // 缺页也保留本地封面槽，避免回退到远端封面或向加载器提交无效下标。
                val page = remember(downloaded) {
                    downloaded.imagePages().slot(0)?.let { DownloadPage(downloaded.key, it, downloaded.owner) }
                }
                PixivImage(null, image, item.title, downloaded = page)
            },
        )
    }
}
