package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.heroBoundsModifier
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.image.PixivImage

/**
 * 沉浸式封面 banner（仅作背景，无视差），底部渐变过渡到 surface。
 * hero 元素必须由本组件独占且恒组合：seed 占位 → 同一容器原地转真图，否则子树硬切会让
 * SharedTransition 重播进入动画（闪现）。双层渲染（底层 seed / 顶层真图）消除 URL 不同源的接棒空窗。
 */
@Composable
internal fun NovelBanner(
    detail: Novel?,
    seed: HeroSeed?,
    fallbackId: Long?,
    height: Dp,
) {
    // hero 挂点需要稳定作品 id：详情数据优先，数据未到时用路由参数兜底；两者皆无则无从衔接 morph
    val heroId = detail?.id ?: fallbackId ?: return
    NovelBannerLayout(
        height = height,
        coverModifier = Modifier.heroBoundsModifier(novelCoverKey(heroId)),
    ) {
        // 底层垫 seed 封面：列表已缓存可即时出图，真图未缓存期间由它兜底
        val seedCoverUrl = seed?.coverUrl?.takeIf { it.isNotBlank() }
        if (seedCoverUrl != null) {
            PixivImage(
                url = seedCoverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        // 顶层真图 medium 优先保画质；有 seed 垫底时占位色取透明，否则 PixivImage 默认不透明
        // 占位会盖住 seed，在真图未缓存时重新出现空窗
        if (detail != null) {
            PixivImage(
                url = detail.image_urls?.medium ?: detail.image_urls?.square_medium,
                contentDescription = detail.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholderColor = if (seedCoverUrl != null) Color.Transparent else null,
            )
        }
    }
}
