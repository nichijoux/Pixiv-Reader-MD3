package com.pixiv.reader.core.ui.component.grid

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ranking.ui.RankingBannerSkeleton
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.feature.manga.MangaContentType
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

/** 首页和漫画页共用下拉手势、状态切换及榜单占位，网格的图片加载器由宿主提供。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IllustrationFeed(
    page: PagedUiState<*>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    mangaTab: MangaContentType? = null,
    onOpenRanking: (() -> Unit)? = null,
    content: @Composable (header: (@Composable () -> Unit)?) -> Unit,
) {
    RefreshHapticEffect(isRefreshing)
    val phase = feedPhase(page.isLoading || isRefreshing, page.hasContent, page.error != null)
    val header: (@Composable () -> Unit)? = when {
        onOpenRanking == null -> null
        mangaTab == MangaContentType.MANGA -> ({
            RankingBanner(
                title = stringResource(Res.string.manga_ranking_title),
                desc = stringResource(Res.string.manga_ranking_banner_desc),
                onClick = onOpenRanking,
            )
        })
        mangaTab == MangaContentType.ILLUST -> ({
            RankingBanner(
                title = stringResource(Res.string.illust_ranking_title),
                desc = stringResource(Res.string.illust_ranking_banner_desc),
                onClick = onOpenRanking,
            )
        })
        else -> null
    }
    PullToRefreshBox(isRefreshing, onRefresh, modifier.fillMaxSize()) {
        val body: @Composable (FeedPhase) -> Unit = { current ->
            when (current) {
                FeedPhase.LOADING -> IllustWaterfallSkeleton(
                    header = if (header == null) null else ({ RankingBannerSkeleton() }),
                )
                FeedPhase.ERROR -> ErrorBox(
                    message = page.error,
                    onRetry = onRetry,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
                FeedPhase.EMPTY -> {
                    // 让空态也能触发下拉刷新。
                    val scroll = Modifier.verticalScroll(rememberScrollState())
                    if (mangaTab == null) {
                        EmptyBox(stringResource(Res.string.home_empty), modifier = scroll)
                    } else {
                        Box(Modifier.fillMaxSize().then(scroll), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(when (mangaTab) {
                                    MangaContentType.MANGA -> Res.string.manga_empty
                                    MangaContentType.ILLUST -> Res.string.manga_illust_empty
                                    MangaContentType.UGOIRA -> Res.string.manga_ugoira_empty
                                }),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(32.dp),
                            )
                        }
                    }
                }
                FeedPhase.CONTENT -> content(header)
            }
        }
        if (mangaTab == null) {
            Crossfade(
                targetState = phase,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "homeFeedPhase",
                content = body,
            )
        } else body(phase)
    }
}
