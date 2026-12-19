package com.pixiv.reader.feature.user.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import com.pixiv.reader.core.data.DownloadWindow
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.user.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DownloadListUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun progressIsPerScopeAndAppendingAPageKeepsTheVisibleBook() {
        val entries = List(120) { index ->
            DownloadEntryEntity(
                targetId = if (index == 0) 1L else index.toLong(),
                targetType = "novel",
                status = if (index < 3) "downloading" else "done",
                title = "book-$index",
                format = "TXT",
                scopeKey = if (index == 0) "series" else "",
            )
        }
        val progress = mutableStateOf(emptyMap<DownloadTaskKey, Int>())
        var limit by mutableIntStateOf(60)
        var requests = 0
        compose.setContent {
            PixivReaderTheme(dynamicColor = false) {
                NovelDownloadList(
                    page = DownloadWindow(entries.take(limit), limit, limit < entries.size),
                    progress = progress,
                    loadingMore = false,
                    onLoadMore = {
                        requests++
                        limit += 60
                    },
                    onOpen = {}, onRetry = {}, onDelete = {},
                )
            }
        }
        compose.runOnIdle {
            progress.value = mapOf(DownloadTaskKey(entries[0]) to 40, DownloadTaskKey(entries[1]) to 70)
        }
        val list = compose.onNode(hasScrollToIndexAction())
        compose.onNodeWithText(compose.activity.getString(R.string.downloads_downloading, 40)).assertIsDisplayed()
        list.performScrollToIndex(1)
        compose.onNodeWithText(compose.activity.getString(R.string.downloads_downloading, 70)).assertIsDisplayed()
        list.performScrollToIndex(60)
        compose.waitUntil(5_000) { limit == 120 }
        compose.onNodeWithText("book-59").assertIsDisplayed()
        compose.runOnIdle { progress.value = mapOf(DownloadTaskKey(entries[0]) to 80) }
        compose.onNodeWithText("book-59").assertIsDisplayed()
        list.performScrollToIndex(119)
        compose.onNodeWithText("book-119").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, requests) }
    }
}
