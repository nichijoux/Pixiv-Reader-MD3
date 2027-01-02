package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 沉浸式 banner + 标题信息 + 操作行 + 系列目录（手机限高滚动 / 平板左栏固定，滚动互不影响）。
 * hero 元素由 banner 独占并恒组合：数据未到以 seed 占位，到达后同一容器原地转真图，否则子树硬切会闪现。
 */
@Composable
fun NovelDetailLayout(
    useTabletLayout: Boolean,
    tocMaxHeight: Dp,
    seriesNovels: List<NovelChapterInfo>,
    seriesId: Long?,
    currentNovelId: Long,
    onOpenSeries: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    bottomContentPadding: Dp = 0.dp,
    seriesFooter: (@Composable () -> Unit)? = null,
    banner: @Composable (Dp) -> Unit,
    infoSection: @Composable (Boolean) -> Unit,
) {
    val hasTabletToc = useTabletLayout && seriesNovels.isNotEmpty()
    // 高度与目录异步到达解耦，封面在数据补齐时保持原位。
    val bannerHeight = novelBannerHeight(useTabletLayout)
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomContentPadding),
        ) {
            item(key = "banner") {
                banner(bannerHeight)
            }
            item(key = "info_actions") {
                if (hasTabletToc) {
                    // 正文避开左目录宽度
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = NOVEL_TOC_PANEL_WIDTH + Spacing.lg),
                    ) {
                        Column(Modifier.fillMaxWidth()) { infoSection(false) }
                    }
                } else {
                    AdaptiveContentBox {
                        Column { infoSection(true) }
                    }
                }
            }
            // 手机/单栏模式系列目录：限高内部滚动，不随分册数量增高
            if (!useTabletLayout && seriesNovels.isNotEmpty()) {
                item(key = "series_toc") {
                    AdaptiveContentBox {
                        NovelTocList(
                            seriesNovels = seriesNovels,
                            currentId = currentNovelId,
                            seriesId = seriesId,
                            onOpenNovel = onOpenNovel,
                            onOpenSeries = onOpenSeries,
                            maxHeight = tocMaxHeight,
                            footer = seriesFooter,
                        )
                    }
                }
            }
        }
        // 平板有系列时左侧目录浮层：从 banner 底部开始固定，不随正文滚动
        if (hasTabletToc) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = bannerHeight, start = Spacing.lg),
            ) {
                NovelTocList(
                    seriesNovels = seriesNovels,
                    currentId = currentNovelId,
                    seriesId = seriesId,
                    onOpenNovel = onOpenNovel,
                    onOpenSeries = onOpenSeries,
                    maxHeight = null,
                    footer = seriesFooter,
                    modifier = Modifier
                        .width(NOVEL_TOC_PANEL_WIDTH)
                        .fillMaxHeight(),
                )
            }
        }
        // 统一置于左上角（位于 banner 内不与下方左目录重叠），避免系列加载后返回钮左右跳位
        if (onBack != null) {
            FloatingBackButton(onBack = onBack, modifier = Modifier.align(Alignment.TopStart))
        }
    }
}

@Composable
fun NovelActions(
    exportStatus: String?,
    onRead: () -> Unit,
    progressPercentage: Int? = null,
) {
    Column(modifier = Modifier.padding(Spacing.lg)) {
        val pct = progressPercentage?.takeIf { it in 1..99 }
        val readLabel = if (pct != null) {
            stringResource(Res.string.novel_continue_reading_pct, pct).replace("%%", "%")
        } else {
            stringResource(Res.string.novel_start_reading)
        }
        Button(
            onClick = onRead, modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                Icons.Filled.AutoStories,
                contentDescription = null,
                modifier = Modifier.size(Sizes.s18)
            )
            Text(
                text = readLabel,
                style = novelReadButtonStyle(),
                modifier = Modifier.padding(start = Spacing.xsPlus),
            )
        }
        if (!exportStatus.isNullOrBlank()) {
            Text(
                text = exportStatus,
                style = novelMetaStyle(),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}
