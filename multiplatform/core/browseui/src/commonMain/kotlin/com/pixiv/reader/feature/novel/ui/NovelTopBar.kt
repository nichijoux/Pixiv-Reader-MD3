package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.pager.rememberPagerState
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.FeedPager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.pixiv.reader.core.common.config.NovelChannel
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentTitle
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovelTopBar(
    onOpenDocument: () -> Unit,
    onOpenNovelRanking: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = {
            AdaptiveContentTitle(stringResource(Res.string.novel_title))
        },
        actions = {
            IconButton(onClick = onOpenDocument) {
                Icon(
                    Icons.Filled.FolderOpen,
                    contentDescription = stringResource(Res.string.novel_open_document),
                )
            }
            IconButton(
                onClick = onOpenNovelRanking,
                modifier = Modifier.appTourTarget(
                    target = AppTourTarget.NOVEL_RANKING,
                    shape = RevealShape.Circle,
                    padding = PaddingValues(4.dp),
                ),
            ) {
                Icon(
                    Icons.Filled.Leaderboard,
                    contentDescription = stringResource(Res.string.novel_cd_ranking),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

@Composable
fun NovelTabs(activePage: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val tabLabels = listOf(
        Res.string.novel_tab_recommend,
        Res.string.novel_tab_follow,
        Res.string.novel_tab_watchlist,
    )
    // 等宽铺满；选中态跟 Pager 落页，点击反向滚页
    PrimaryTabRow(
        modifier = modifier
            .appTourTarget(
                target = AppTourTarget.NOVEL_TABS,
                shape = RevealShape.RoundRect(12.dp),
                padding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
            ),
        selectedTabIndex = activePage.coerceIn(0, 2),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        tabLabels.forEachIndexed { index, labelRes ->
            Tab(
                selected = activePage == index,
                onClick = { onSelect(index) },
                text = { Text(stringResource(labelRes)) },
            )
        }
    }

}

@Composable
fun ColumnScope.NovelChannelPages(
    initial: NovelChannel = NovelChannel.RECOMMEND,
    readDefault: (suspend () -> NovelChannel)? = null,
    onSelect: (NovelChannel) -> Unit,
    recent: @Composable () -> Unit,
    content: @Composable (NovelChannel, Boolean) -> Unit,
) {
    val pager = rememberPagerState(initialPage = initial.ordinal) { NovelChannel.entries.size }
    // 首次读盘前不抢载推荐。进程恢复时优先使用 Pager 保存的页签。
    var ready by rememberSaveable { mutableStateOf(readDefault == null) }
    LaunchedEffect(Unit) {
        if (!ready) {
            readDefault?.let { pager.scrollToPage(it().ordinal) }
            ready = true
        }
    }
    LaunchedEffect(ready, pager.currentPage) {
        if (ready) onSelect(NovelChannel.entries[pager.currentPage])
    }
    FeedPager(pager, header = { select ->
        NovelTabs(pager.currentPage, select, Modifier.heroReturnChrome())
        recent()
    }) { page, current -> content(NovelChannel.entries[page], ready && current) }
}
