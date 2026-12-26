package com.pixiv.reader.feature.follow.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.feature.follow.data.FollowFeedItem

@Composable
internal fun FollowFeedItemCard(
    item: FollowFeedItem,
    visible: List<FollowFeedItem>,
    modifier: Modifier = Modifier,
    onSearchTag: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleIllustFavorite: (Long, Boolean) -> Unit,
    onToggleNovelFavorite: (Long, Boolean) -> Unit,
) {
    when (item) {
        is FollowFeedItem.IllustItem -> {
            val illust = item.illust
            IllustCard(
                illust = illust,
                onClick = { onOpenIllust(illust.id) },
                browseItems = { visible.mapNotNull { (it as? FollowFeedItem.IllustItem)?.illust } },
                modifier = modifier,
                onTagClick = onSearchTag,
                onToggleFavorite = { fav -> onToggleIllustFavorite(illust.id, fav) },
                onOpenAuthor = { illust.user?.id?.let(onOpenUser) },
            )
        }

        is FollowFeedItem.NovelItem -> {
            val novel = item.novel
            NovelCard(
                novel = novel.toCardData(),
                onClick = { onOpenNovel(novel.id) },
                coverWidth = 88.dp,
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { fav -> onToggleNovelFavorite(novel.id, fav) },
                onTagClick = onSearchTag,
                onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                modifier = modifier,
            )
        }
    }
}

/** 插画/小说前缀区分：混合流内同 id 不会撞 key。 */
internal val FollowFeedItem.key: String
    get() = when (this) {
        is FollowFeedItem.IllustItem -> "i_${illust.id}"
        is FollowFeedItem.NovelItem -> "n_${novel.id}"
    }
