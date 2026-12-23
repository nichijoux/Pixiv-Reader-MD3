package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.ViewerScrim
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.drop

@Composable
fun <T> LocalIllustLayout(
    title: String,
    pages: List<T>?,
    initialIndex: Int,
    total: Int,
    partialNotice: String?,
    pageNumber: (T) -> Int,
    onPageSettled: suspend (Int) -> Unit,
    onBack: () -> Unit,
    onOpenOnline: () -> Unit,
    image: @Composable (T, String, (Boolean) -> Unit, () -> Unit) -> Unit,
) {
    var showBars by remember { mutableStateOf(true) }
    Box(
        modifier = Modifier.fillMaxSize().background(ViewerScrim),
        contentAlignment = Alignment.Center,
    ) {
        when {
            pages == null -> CircularProgressIndicator(color = Color.White)
            pages.isEmpty() -> Text(
                text = stringResource(Res.string.offline_image_missing),
                color = Color.White,
                modifier = Modifier.padding(Spacing.lg),
            )
            else -> key(pages) {
                val pager = rememberPagerState(initialPage = initialIndex) { pages.size }
                var zoomedPage by remember { mutableStateOf<Int?>(null) }
                val save by rememberUpdatedState(onPageSettled)
                LaunchedEffect(pager) {
                    snapshotFlow { pager.settledPage }.drop(1).collect { save(it) }
                }
                HorizontalPager(
                    state = pager,
                    key = { pageNumber(pages[it]) },
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = pager.currentPage != zoomedPage,
                ) { index ->
                    val page = pages[index]
                    val description = stringResource(Res.string.offline_image_page, pageNumber(page), total)
                    image(page, description, { zoomed ->
                        if (zoomed) zoomedPage = index
                        else if (index == zoomedPage) zoomedPage = null
                    }) { showBars = !showBars }
                }
                if (showBars) {
                    Column(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(ImageScrim).navigationBarsPadding().padding(Spacing.sm),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(Res.string.offline_image_page, pageNumber(pages[pager.currentPage]), total),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                        if (partialNotice != null) {
                            Text(partialNotice, style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                    }
                }
            }
        }
        if (showBars) {
            Row(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(ImageScrim).statusBarsPadding().padding(horizontal = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackIconButton(onClick = onBack, tint = Color.White)
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = onOpenOnline) {
                    Text(stringResource(Res.string.offline_image_online_detail), color = Color.White)
                }
            }
        }
    }
}
