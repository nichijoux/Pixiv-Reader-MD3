package com.pixiv.reader.feature.bookmark

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.component.layout.WorkDetailOverlay
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun BookmarkScreen(
    detail: WorkDetailState,
    selecting: Boolean,
    hasVisible: Boolean,
    onSelectionChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    notifications: @Composable (Modifier) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    content: @Composable ColumnScope.(openIllust: (Long) -> Unit, openNovel: (Long) -> Unit) -> Unit,
) {
    BackHandler(enabled = selecting) { onSelectionChange(false) }
    Scaffold(
        topBar = {
            BookmarkTopBar(
                onBack = detailPaneBackAction(detail.selected) {
                    if (selecting) onSelectionChange(false) else onBack()
                },
                hasVisible = hasVisible,
                selectionMode = selecting,
                onToggle = {
                    if (!selecting) detail.close()
                    onSelectionChange(!selecting)
                },
            )
        },
        snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        WorkDetailOverlay(
            state = detail,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            detailPane = detailPane,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) { openIllust, openNovel ->
            Column(Modifier.fillMaxSize()) { content(openIllust, openNovel) }
        }
    }
}

@Composable
fun ColumnScope.BookmarkPages(
    type: BookmarkType,
    onSelectType: (BookmarkType) -> Unit,
    selecting: Boolean,
    restrict: BookmarkRestrict,
    onSelectRestrict: (BookmarkRestrict) -> Unit,
    tags: List<String?>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
    showFilters: Boolean = true,
    selectionBar: @Composable () -> Unit = {},
    content: @Composable (tab: BookmarkType, current: Boolean) -> Unit,
) {
    val pager = rememberPagerState(initialPage = type.ordinal) { BookmarkType.entries.size }
    LaunchedEffect(pager.currentPage) { onSelectType(BookmarkType.entries[pager.currentPage]) }
    FeedPager(pager, userScrollEnabled = !selecting, header = { select ->
        if (showFilters) {
            AnimatedContent(
                targetState = selecting,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "bookmarkHeaderMode",
            ) { active ->
                if (active) selectionBar()
                else BookmarkFilterHeader(
                    selectedPage = pager.currentPage,
                    onSelectPage = select,
                    restrict = restrict,
                    onSelectRestrict = onSelectRestrict,
                    tags = tags,
                    selectedTag = selectedTag,
                    onSelectTag = onSelectTag,
                )
            }
        }
    }) { index, current ->
        val tab = BookmarkType.entries[index]
        // 相邻页会提前组合，只允许已切换完成的当前数据源续页或进入多选。
        content(tab, current && tab == type)
    }
}

@Composable
fun RemoveBookmarksDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.bookmark_batch_remove_title),
        message = stringResource(Res.string.bookmark_batch_remove_message, count),
        confirmText = stringResource(Res.string.bookmark_batch_remove_confirm),
        variant = ConfirmDialogVariant.DANGER,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
