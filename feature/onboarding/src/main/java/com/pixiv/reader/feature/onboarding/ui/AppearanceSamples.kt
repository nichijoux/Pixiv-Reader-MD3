package com.pixiv.reader.feature.onboarding.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.actions.CardMaskState
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.card.CardBookmark
import com.pixiv.reader.core.ui.component.card.IllustCardLayout
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.feature.onboarding.R

internal data class AppearanceWindow(val screenWidthDp: Int, val landscape: Boolean, val dynamicColor: Boolean)

internal enum class AppearanceCover { DAWN, STARLIGHT }

internal data class AppearanceSample(
    val title: String,
    val author: String,
    val cover: AppearanceCover,
    val pages: Int,
    val width: Int,
    val height: Int,
    val bookmarks: Int,
    val saved: Boolean,
    val tags: List<String> = emptyList(),
)

/** 直接复用平板卡片的展示层。样例不接入真实账号的收藏、长按菜单、屏蔽及详情导航。 */
@Composable
internal fun AppearanceCard(sample: AppearanceSample, clickableTags: Boolean = false) {
    IllustCardLayout(
        title = sample.title,
        coverUrl = null,
        aspectRatio = sample.width.toFloat() / sample.height,
        coverHeight = 150.dp,
        author = CardAuthor(sample.author, null),
        tags = sample.tags,
        isAi = false,
        pageCount = sample.pages,
        bookmarkCount = appearanceCount(sample.bookmarks),
        block = CardBlockGesture(CardMaskState.NONE, {}, null),
        bookmark = CardBookmark(sample.saved, {}),
        onOpenAuthor = {},
        onTagClick = if (clickableTags) ({}) else null,
        modifier = Modifier.fillMaxWidth(),
        compact = LocalIllustDisplayConfig.current.compactCard,
        cover = { modifier -> AppearanceArtwork(sample.cover, sample.title, modifier) },
    )
}

@Composable
internal fun rememberThemeSampleIllust(): AppearanceSample {
    val title = stringResource(R.string.appearance_setup_sample_theme_title)
    val author = stringResource(R.string.appearance_setup_sample_theme_author)
    val tagScenery = stringResource(R.string.appearance_setup_sample_tag_scenery)
    val tagIllust = stringResource(R.string.appearance_setup_sample_tag_illust)
    return remember(title, author, tagScenery, tagIllust) {
        AppearanceSample(
            title = title,
            author = author,
            cover = AppearanceCover.DAWN,
            tags = listOf(tagScenery, tagIllust),
            pages = 1,
            width = 400,
            height = 280,
            bookmarks = 860,
            saved = false,
        )
    }
}

@Composable
internal fun rememberCardSampleIllust(): AppearanceSample {
    val title = stringResource(R.string.appearance_setup_sample_card_title)
    val author = stringResource(R.string.appearance_setup_sample_card_author)
    return remember(title, author) {
        AppearanceSample(
            title = title,
            author = author,
            cover = AppearanceCover.STARLIGHT,
            pages = 3,
            width = 400,
            height = 340,
            bookmarks = 1280,
            saved = true,
        )
    }
}

@Composable
internal fun rememberWaterfallSampleIllusts(): List<AppearanceSample> {
    val title1 = stringResource(R.string.appearance_setup_sample_theme_title)
    val author1 = stringResource(R.string.appearance_setup_sample_theme_author)
    val title2 = stringResource(R.string.appearance_setup_sample_card_title)
    val author2 = stringResource(R.string.appearance_setup_sample_card_author)
    return remember(title1, author1, title2, author2) {
        listOf(
            AppearanceSample(
                title = title2,
                author = author2,
                cover = AppearanceCover.STARLIGHT,
                pages = 3,
                width = 320,
                height = 400,
                bookmarks = 1280,
                saved = true,
            ),
            AppearanceSample(
                title = title1,
                author = author1,
                cover = AppearanceCover.DAWN,
                pages = 1,
                width = 400,
                height = 280,
                bookmarks = 860,
                saved = false,
            ),
            AppearanceSample(
                title = title1,
                author = author1,
                cover = AppearanceCover.DAWN,
                pages = 2,
                width = 360,
                height = 320,
                bookmarks = 640,
                saved = false,
            ),
            AppearanceSample(
                title = title2,
                author = author2,
                cover = AppearanceCover.STARLIGHT,
                pages = 1,
                width = 340,
                height = 420,
                bookmarks = 1520,
                saved = true,
            ),
            AppearanceSample(
                title = title2,
                author = author2,
                cover = AppearanceCover.STARLIGHT,
                pages = 4,
                width = 380,
                height = 300,
                bookmarks = 920,
                saved = false,
            ),
            AppearanceSample(
                title = title1,
                author = author1,
                cover = AppearanceCover.DAWN,
                pages = 1,
                width = 320,
                height = 380,
                bookmarks = 730,
                saved = true,
            ),
        )
    }
}
