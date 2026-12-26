package com.pixiv.reader.core.data

import com.pixiv.api.model.Illust
import com.pixiv.api.model.WebIllustPage
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.feed.artworkDetail
import com.pixiv.reader.core.network.feed.relatedArtwork
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import com.pixiv.reader.core.network.session.PixivRepository
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

class IllustRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) {
    suspend fun detail(id: Long) = client.api.artworkDetail(id)
    suspend fun pageSizes(id: Long) = client.webApi.getIllustPages(id).body.orEmpty()
    suspend fun detailSizes(id: Long, pages: List<IllustPageInfo>) = pages.withPageSizes(pageSizes(id), requireSameCount = false)
    suspend fun related(id: Long, cursor: String? = null) = client.api.relatedArtwork(id, cursor)

    suspend fun recordVisit(illust: Illust) = history.replaceTop(
        BrowseHistoryEntity(
            targetType = "illust",
            targetId = illust.id,
            title = illust.title,
            coverUrl = illust.bestCoverUrl,
            payloadJson = illust.snapshotPayload(includeBookmarkState = false),
        ),
    )

    suspend fun saveImage(url: String, file: File) = withContext(Dispatchers.IO) {
        client.imageClient.newCall(Request.Builder().url(url).build()).executeCancellable { response ->
            check(response.isSuccessful)
            val body = checkNotNull(response.body)
            file.outputStream().use { output -> body.byteStream().use { it.copyTo(output) } }
            Unit
        }
    }
}

// 网页接口只有页序，没有 URL。查看器已有解码尺寸时，页数不一致就保留整组原值。
fun List<IllustPageInfo>.withPageSizes(sizes: List<WebIllustPage>, requireSameCount: Boolean): List<IllustPageInfo> {
    if (sizes.isEmpty() || (requireSameCount && size != sizes.size)) return this
    return mapIndexed { index, page ->
        val size = sizes.getOrNull(index)
        if (size != null && size.width > 0 && size.height > 0) page.copy(width = size.width, height = size.height)
        else page
    }
}
