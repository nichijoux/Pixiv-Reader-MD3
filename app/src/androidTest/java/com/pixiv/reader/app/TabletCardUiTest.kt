package com.pixiv.reader.app

import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.cardWork
import com.pixiv.reader.core.network.feed.UserEntry
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.card.SeriesCardLayout
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** 固定静态配色、密度和离线数据，便于同一模拟器在组件抽取前后逐像素复验。 */
class TabletCardUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun lightCards() = cards(false)
    @Test fun darkCards() = cards(true)

    @Test fun phoneAuthorFeedback() = authorFeedback(360, false)
    @Test fun tabletAuthorFeedback() = authorFeedback(760, true)

    private fun authorFeedback(width: Int, dark: Boolean) {
        val events = mutableListOf<String>()
        lateinit var inputMode: InputModeManager
        compose.setContent {
            inputMode = LocalInputModeManager.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = minOf(1f, constraints.maxWidth / width.toFloat(), constraints.maxHeight / 800f)
                CompositionLocalProvider(LocalDensity provides Density(scale)) {
                    PixivReaderTheme(darkTheme = dark, dynamicColor = false) {
                        Surface(Modifier.width(width.dp)) {
                            Column {
                                AuthorHeaders("Alice") { events += it }
                                AuthorComment(isMine = dark) { events += it }
                            }
                        }
                    }
                }
            }
        }
        for (name in listOf("Alice", "Bob", "Cora", "S", "Sora")) {
            val link = compose.onNodeWithText(name).assertIsDisplayed()
            fun snapshot() = link.captureToImage().asAndroidBitmap()
            val idle = snapshot()
            val x = idle.width / 2
            val y = idle.height / 5
            fun checkRounded(input: String) {
                // Android 的按压波纹由渲染线程绘制，等波纹到达采样点后再检查圆角。
                var active = idle
                compose.waitUntil(3_000) {
                    active = snapshot()
                    active.getPixel(x, y) != idle.getPixel(x, y)
                }
                for (cx in listOf(1, idle.width - 2)) {
                    for (cy in listOf(1, idle.height - 2)) {
                        assertEquals("$name $input ($cx, $cy)", idle.getPixel(cx, cy), active.getPixel(cx, cy))
                    }
                }
            }
            link.performMouseInput { enter(center) }
            checkRounded("悬停")
            link.performMouseInput { exit() }
            compose.waitUntil(3_000) { snapshot().getPixel(x, y) == idle.getPixel(x, y) }
            link.performTouchInput { down(center) }
            try {
                checkRounded("按压")
            } finally {
                link.performTouchInput { up() }
            }
            compose.waitUntil(3_000) { snapshot().getPixel(x, y) == idle.getPixel(x, y) }
            compose.runOnIdle { assertTrue(inputMode.requestInputMode(InputMode.Keyboard)) }
            link.requestFocus().assertIsFocused()
            checkRounded("焦点")
            link.performKeyInput { pressKey(Key.Enter) }
        }
        compose.runOnIdle {
            assertEquals(listOf("user:7", "series", "user:8", "user:123", "user:123").flatMap { listOf(it, it) }, events)
        }
    }

    @Test fun seriesUsesLocalizedLabelsAndSeparateAuthorAction() {
        val events = mutableListOf<String>()
        val series = SeriesCardData("Voyages", partsCount = 3, totalChars = 123, isConcluded = true, authorName = "Alice")
        compose.setContent {
            PixivReaderTheme(dynamicColor = false) {
                SeriesCardLayout(
                    data = series,
                    formatCharacters = { formatCountForNovel(it) },
                    onClick = { events += "series" },
                    resources = pixivCardResources,
                    onOpenAuthor = { events += "author" },
                )
            }
        }
        val context = compose.activity
        for (text in listOf(
            context.getString(UiR.string.series_parts, 3),
            context.getString(UiR.string.series_chars, "123"),
            context.getString(UiR.string.series_concluded),
        )) {
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        }
        compose.onNodeWithText("Alice", useUnmergedTree = true).performClick()
        compose.onNodeWithText(series.title, useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(listOf("author", "series"), events) }
    }

    private fun cards(dark: Boolean) {
        val tags = listOf("sky", "sea", "tree", "wind", "cloud", "sun")
        val illustration = Illust(
            id = 41L, title = "Long illustration title on two lines", user = User(6, "Alice"),
            tags = tags.map { Tag(it) }, width = 4, height = 5, page_count = 3,
            total_bookmarks = 731, illust_ai_type = 2, is_bookmarked = true,
        )
        val novel = NovelCardData(
            id = 42L, title = "A voyage to the sea", coverUrl = null, authorId = 7L, authorName = "Bob",
            authorAvatarUrl = null, publishDate = "2026-03-15", seriesTitle = "Voyages", seriesId = 43L,
            favoriteCount = 235, wordCount = 1234, tags = tags, isFavorite = false,
        )
        var event = ""
        val pages = PageActions { target ->
            assertEquals(Destination.Listing(Query(Feed.USER_WORKS, id = 6L, contentType = "illust")), target)
            event = "author"
        }
        compose.setContent {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = minOf(1f, constraints.maxWidth / 760f, constraints.maxHeight / 480f)
                CompositionLocalProvider(LocalDensity provides Density(scale)) {
                    PixivReaderTheme(darkTheme = dark, dynamicColor = false) {
                        Surface(Modifier.size(760.dp, 480.dp).testTag("cards")) {
                            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                illustCards(pages).Card(
                                    illustration, Modifier.width(196.dp), height = 150.dp,
                                    tag = { event = "illust:$it" }, open = { event = "illust" },
                                    favorite = { _, enabled -> event = "heart:$enabled" },
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val cards = userCards(pages)
                                    cards.Card(
                                        UserEntry(novel.cardWork(), null), open = { event = "novel" },
                                        favorite = { _, _ -> }, tag = { event = "novel:$it" }, series = { event = "series:$it" },
                                    )
                                    val selected = novel.copy(id = 44L, title = "Selected", tags = emptyList())
                                    cards.Card(
                                        UserEntry(selected.cardWork(), null), favorite = { _, _ -> }, checked = true,
                                        select = { event = "select" },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("731", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("+3", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("+1", useUnmergedTree = true).assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("tabletScreens") == "true") {
            val bitmap = compose.onNodeWithTag("cards").captureToImage().asAndroidBitmap()
            val file = File(compose.activity.cacheDir, if (dark) "cards-dark.png" else "cards-light.png")
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val root = compose.onRoot(useUnmergedTree = true).fetchSemanticsNode()
            compose.runOnIdle { writeTabletMetrics(File(file.parentFile, file.nameWithoutExtension + ".tsv"), root) }
        }
        fun click(text: String, expected: String) {
            compose.onNodeWithText(text, useUnmergedTree = true).performClick()
            compose.runOnIdle { assertEquals(expected, event) }
        }
        click("Alice", "author")
        click("#cloud", "novel:cloud")
        click("Selected", "select")
        click(illustration.title.orEmpty(), "illust")
    }
}
