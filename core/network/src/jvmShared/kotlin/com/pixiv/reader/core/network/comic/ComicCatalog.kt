package com.pixiv.reader.core.network.comic

import com.pixiv.api.model.ComicWork
import com.pixiv.api.network.ComicApi
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.network.model.chapterEntry
import com.pixiv.reader.core.network.model.details
import com.pixiv.reader.core.network.model.promotion
import com.pixiv.reader.core.network.model.tile

class ComicCatalog(private val api: ComicApi) : ComicSource {
    override suspend fun front(): ComicFront {
        val page = requireNotNull(api.top().data)
        return ComicFront(
            page.banners.orEmpty().filterNotNull().map { it.promotion() },
            page.recentUpdatedOfficialWorks.orEmpty().filterNotNull().filter { it.id > 0L }
                .distinctBy { it.id }.map { it.tile() },
        )
    }

    override suspend fun labels(): List<String> = requireNotNull(api.weeklyRankingLabels().data)
        .labels.orEmpty().filterNotNull().filter(String::isNotBlank).distinct()

    override suspend fun rankings(label: String, weekly: Boolean): List<ComicTile> {
        require(label.isNotBlank())
        val response = if (weekly) api.weeklyRanking(label) else api.popularityRanking(label)
        return requireNotNull(response.data).ranking.orEmpty().filterNotNull().filter { it.id > 0L }
            .distinctBy { it.id }.map { it.tile() }
    }

    override suspend fun find(text: String, page: Int): List<ComicTile?> {
        require(text.isNotBlank() && page > 0)
        val data = requireNotNull(api.searchWorks(text.trim(), page).data)
        val rows: List<ComicWork?> = data.officialWorks.orEmpty()
        return rows.map { it?.tile() }
    }

    override suspend fun work(id: Long): ComicDetails {
        require(id > 0L)
        val data = requireNotNull(api.work(id).data?.officialWork)
        require(data.id == id)
        return data.details()
    }

    override suspend fun chapters(id: Long, ascending: Boolean): List<ComicChapterEntry> {
        require(id > 0L)
        val page = requireNotNull(api.episodes(id, if (ascending) "asc" else "desc").data)
        return page.episodes.orEmpty().filterNotNull().filter { it.episode != null }.map { it.chapterEntry() }
    }
}
