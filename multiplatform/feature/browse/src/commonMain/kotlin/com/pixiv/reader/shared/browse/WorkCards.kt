package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.actions.WorkCards
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.chooseCover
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
    val downloaded = entry.takeIf { it.state == "done" && it.key.format == "original" }
    desktopCards().Card(
        entry.work, open = { onOpen() }, localOnly = true, download = status, badge = formatBadge,
        cover = if (downloaded == null) null else { image ->
            // 缺页也保留本地封面槽，避免回退到远端封面或向加载器提交无效下标。
            val page = remember(downloaded) {
                downloaded.imagePages().slot(0)?.let { DownloadPage(downloaded.key, it, downloaded.owner) }
            }
            PixivImage(null, image, entry.work.title, downloaded = page)
        },
    )
}

@Composable
internal fun desktopCards(): WorkCards<Work, Work> {
    val app = LocalApp.current
    val host = LocalCards.current
    val rules = LocalFeedFilter.current
    val quality = LocalIllustDisplayConfig.current.thumbQuality
    return remember(app, host, rules, quality) {
        WorkCards(
            app, host,
            display = { row ->
                // 详情共用一张覆盖表，只有当前作品的内容变化才需要重组这张卡片。
                remember(app, row) { derivedStateOf { app.latest(row) } }.value
            },
            payload = { _, shown -> shown },
            id = Work::id, animated = { it.kind == Kind.UGOIRA },
            count = app.actions::count, characters = app.actions::novelCount,
            imageTag = app::searchIllustTag, context = { contextMenu(true, it) },
            coverUrl = { quality.chooseCover(it.cover, it.pages.firstOrNull()) },
            blocked = { item, local -> item.blockKey in rules.blockedWorks || local && !rules.allows(item) },
        )
    }
}
