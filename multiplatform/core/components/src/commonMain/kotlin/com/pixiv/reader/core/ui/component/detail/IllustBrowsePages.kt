package com.pixiv.reader.core.ui.component.detail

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

/** 详情页横滑切图会话快照：携带去重后的作品 ID 列表与各作品封面种子。 */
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
