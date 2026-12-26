package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.common.config.coverAspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage

// 先过滤再计数。窗口已满且右侧够半窗时停止扫描，避免点击列表前部仍遍历全部作品。
fun <T, K : Any> Iterable<T>.browseWindow(target: K, limit: Int, key: (T) -> K?): List<T> {
    if (limit <= 0) return emptyList()
    val window = ArrayDeque<T>()
    val seen = HashSet<K>()
    var selected = -1
    for (item in this) {
        val id = key(item) ?: continue
        if (!seen.add(id)) continue
        if (id == target) selected = seen.size - 1
        if (window.size == limit) window.removeFirst()
        window.addLast(item)
        if (selected >= 0 && window.size == limit && seen.size - selected >= limit / 2) break
    }
    return if (selected < 0) emptyList() else window
}

fun previewSeed(cover: String?, width: Int, height: Int, title: String?, author: String?): HeroSeed? =
    cover?.takeIf(String::isNotBlank)?.let { HeroSeed(it, coverAspectRatio(width, height), title, author) }

/** 横滑会话只携带可见作品和各自的封面种子。 */
data class IllustBrowseSession(
    val illustIds: List<Long>,
    val initialIndex: Int,
    val seeds: Map<Long, HeroSeed>,
)

@Composable
fun IllustBrowsePages(
    state: PagerState,
    session: IllustBrowseSession?,
    initialId: Long,
    initialSeed: HeroSeed?,
    activeId: Long,
    preview: @Composable (id: Long, seed: HeroSeed?) -> Unit,
    content: @Composable (HeroSeed?) -> Unit,
) {
    if (session == null || session.illustIds.size <= 1) {
        content(initialSeed)
        return
    }
    val parentHeroEnabled = LocalHeroMorphEnabled.current
    HorizontalPager(
        state = state,
        beyondViewportPageCount = 1,
        key = { session.illustIds[it] },
        modifier = Modifier.fillMaxSize(),
    ) { index ->
        val id = session.illustIds[index]
        val active = id == activeId
        val seed = if (id == initialId) initialSeed ?: session.seeds[id] else session.seeds[id]
        // 只有落页作品可以接管封面转场，预加载邻页不触发历史记录或动图请求。
        CompositionLocalProvider(LocalHeroMorphEnabled provides (parentHeroEnabled && active)) {
            if (active) content(seed) else preview(id, seed)
        }
    }
}

@Composable
fun IllustSwipePreviewPage(previewSeed: HeroSeed?, title: String?) {
    if (previewSeed == null) {
        IllustDetailSkeleton()
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        PixivImage(
            url = previewSeed.coverUrl.ifBlank { null },
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio((previewSeed.aspectRatio ?: 1.5f).coerceIn(0.4f, 2.5f)),
        )
        IllustInfoSkeleton(title = previewSeed.title ?: title, author = previewSeed.author)
    }
}
