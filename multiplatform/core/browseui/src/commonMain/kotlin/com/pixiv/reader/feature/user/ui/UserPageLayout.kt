package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.state.UserSection
import kotlin.math.roundToInt
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun UserPageTopBar(
    title: String,
    onBack: () -> Unit,
    hasUser: Boolean,
    isSelf: Boolean,
    isLocalBlocked: Boolean,
    confirmedZeroWorks: Boolean,
    onToggleLocalBlock: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    BackTopAppBar(
        title = title,
        onBack = onBack,
        modifier = Modifier.heroReturnChrome(),
        singleLineOverflow = TextOverflow.Ellipsis,
        actions = {
            if (hasUser) {
                if (!isSelf) {
                    IconButton(onClick = onToggleLocalBlock) {
                        Icon(
                            imageVector = if (isLocalBlocked) Icons.Filled.PersonOff else Icons.Outlined.PersonOff,
                            contentDescription = stringResource(
                                if (isLocalBlocked) Res.string.cd_local_unblock_user
                                else Res.string.cd_local_block_user,
                            ),
                            tint = if (isLocalBlocked) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (onDownload != null) {
                    IconButton(
                        onClick = onDownload,
                        enabled = !confirmedZeroWorks,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = stringResource(Res.string.batch_sheet_title),
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun userDetailActions(
    detailOpen: Boolean,
    confirmedZeroWorks: Boolean,
    onOpenBookmarks: () -> Unit,
    onOpenFollowing: () -> Unit,
    onDownload: () -> Unit,
): List<DetailBottomAction> {
    // 作品打开后只显示右栏操作，批量下载回到画师页顶栏。
    if (detailOpen || !floatingDetailActionsEnabled) return emptyList()
    return listOf(
        DetailBottomAction(
            icon = Icons.Filled.Favorite,
            label = stringResource(Res.string.user_bookmarks_title),
            accent = SettingAccentPink,
            onClick = onOpenBookmarks,
        ),
        DetailBottomAction(
            icon = Icons.Filled.People,
            label = stringResource(Res.string.user_following_title),
            accent = SettingAccentTeal,
            onClick = onOpenFollowing,
        ),
        DetailBottomAction(
            icon = Icons.Outlined.Download,
            label = stringResource(Res.string.batch_sheet_title),
            enabled = !confirmedZeroWorks,
            accent = SettingAccentBlue,
            onClick = onDownload,
        ),
    )
}

@Composable
fun UserSectionLayout(
    pagerState: PagerState,
    actions: List<DetailBottomAction>,
    onSelect: (UserSection, Boolean) -> Unit,
    profile: @Composable () -> Unit,
    details: @Composable () -> Unit,
    page: @Composable (section: UserSection, mangaSeries: Boolean, active: Boolean) -> Unit,
) {
    var manga by rememberSaveable { mutableStateOf(false) }
    val seriesState = rememberSaveableStateHolder()
    // ── 个人头部折叠（下滑收起简介 + 统计行；头像/关注/拉黑行与分区 Tab 常驻）──
    // headerMaxPx：可折叠区自然总高（内容测量回写）；headerCollapsePx：已收起高度（0..headerMaxPx）
    var headerMaxPx by remember { mutableStateOf(0) }
    var headerCollapsePx by remember { mutableStateOf(0f) }
    val headerNestedScroll = remember(headerMaxPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 上滑（dy < 0）：列表滚动前先把头部收完，消费对应位移
                if (available.y < 0f && headerCollapsePx < headerMaxPx) {
                    val previous = headerCollapsePx
                    headerCollapsePx = (headerCollapsePx - available.y).coerceAtMost(headerMaxPx.toFloat())
                    return Offset(0f, previous - headerCollapsePx)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // 下滑（dy > 0）：列表已滚到顶（内容未消费的位移）时先展开头部
                if (available.y > 0f && headerCollapsePx > 0f) {
                    val previous = headerCollapsePx
                    headerCollapsePx = (headerCollapsePx - available.y).coerceAtLeast(0f)
                    return Offset(0f, previous - headerCollapsePx)
                }
                return Offset.Zero
            }
        }
    }
    DetailActionOverlay(actions, scrollKey = pagerState.settledPage) { bottom ->
        CompositionLocalProvider(LocalNavBarBottomPadding provides LocalNavBarBottomPadding.current + bottom) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(headerNestedScroll),
            ) {
                profile()
                // 显示高度 = 总高 - 已折叠，内容整体上移并裁剪（简介先收，统计行最后消失）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            // 内容按自然高度测量（放开 maxHeight），裁剪由本容器负责
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
                            )
                            val visible = if (headerMaxPx == 0) {
                                placeable.height
                            } else {
                                (headerMaxPx - headerCollapsePx.roundToInt()).coerceAtLeast(0)
                            }
                            layout(placeable.width, visible) {
                                placeable.place(0, -headerCollapsePx.roundToInt())
                            }
                        },
                ) {
                    Box(
                        modifier = Modifier.onSizeChanged { size ->
                            if (size.height > 0) headerMaxPx = size.height
                        },
                    ) {
                        details()
                    }
                }
                // 选中态跟 Pager 落页，点击反向滚页，落页同步分区（未加载则加载该段）
                SegmentedPager(
                    tabs = UserSection.entries,
                    modifier = Modifier
                        .heroReturnChrome()
                        .background(MaterialTheme.colorScheme.surface),
                    state = pagerState,
                    onSelect = { onSelect(it, it == UserSection.SERIES && manga) },
                    tabLabel = { it.labelRes },
                    pagerModifier = Modifier.weight(1f),
                    pageContent = { index, tab ->
                        val active = index == pagerState.currentPage
                        if (tab == UserSection.SERIES) {
                            Column(Modifier.fillMaxSize()) {
                                UserSeriesChooser(manga) {
                                    manga = it
                                    if (active) onSelect(tab, it)
                                }
                                seriesState.SaveableStateProvider(manga) { page(tab, manga, active) }
                            }
                        } else page(tab, false, active)
                    },
                )
            }
        }
    }
}

@Composable
private fun UserSeriesChooser(mangaTab: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        CompactFilterChip(
            label = stringResource(Res.string.user_series_tab_novel),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            selected = !mangaTab,
            accent = SettingAccentBlue,
            onClick = { onSelect(false) },
        )
        CompactFilterChip(
            label = stringResource(Res.string.user_series_tab_manga),
            icon = Icons.Filled.CollectionsBookmark,
            selected = mangaTab,
            accent = SettingAccentOrange,
            onClick = { onSelect(true) },
        )
    }
}
