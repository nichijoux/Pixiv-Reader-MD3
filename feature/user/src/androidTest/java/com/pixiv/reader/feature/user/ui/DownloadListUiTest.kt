package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.PageActions
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import com.pixiv.reader.core.data.DownloadLinks
import com.pixiv.reader.core.data.DownloadWindow
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.core.download.downloadRow
import com.pixiv.reader.feature.user.state.DownloadFilter
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class DownloadListUiTest {
    private val pages = PageActions { error("下载卡片不应跳转到在线页面") }
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun exportDialogKeepsBothScopesWhenTheListEmptiesAndRejectsAStaleLogin() {
        val rows = listOf(DownloadEntryEntity(7, "illust", status = "done"), DownloadEntryEntity(8, "illust"))
        val filter = DownloadListFilter(DownloadQueueFilter.DONE, "", null)
        var visible by mutableStateOf(rows)
        val sent = mutableListOf<DownloadLinks>()
        var current = true
        var failures = 0
        compose.setContent {
            PixivReaderTheme(dynamicColor = false) {
                DownloadLinksMenu(
                    visible = visible.isNotEmpty(),
                    prepare = { DownloadLinkRequest(it, visible, filter) { current } },
                    collect = { entries, _ -> DownloadLinks(entries.size, entries.map { "https://img/${it.targetId}" }) },
                    send = { result, _ -> sent += result },
                    onFailure = { failures++ },
                    shareLabel = "Save",
                    confirmLabel = "Write",
                )
            }
        }
        fun open() {
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.downloads_export_links_title)).performClick()
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithText(compose.activity.getString(R.string.downloads_export_links_summary, 1, 1)).assertIsDisplayed()
        }
        open()
        compose.runOnIdle { visible = emptyList() }
        compose.onNodeWithText(compose.activity.getString(R.string.downloads_export_links_all)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.downloads_export_links_summary, 2, 2)).assertIsDisplayed()
        compose.onNodeWithText("Write").performClick()
        compose.runOnIdle {
            assertEquals(listOf(DownloadLinks(2, listOf("https://img/7", "https://img/8"))), sent)
            visible = rows
        }
        open()
        compose.runOnIdle { current = false }
        compose.onNodeWithText("Write").performClick()
        compose.runOnIdle {
            assertEquals(1, failures)
            assertEquals(1, sent.size)
        }
    }

    @Test fun cancelledSelectionRetriesOnlyTheVisibleScopeAndHidesManagedActions() {
        var row by mutableStateOf(DownloadEntryEntity(73, "novel", title = "entry", format = "TXT",
            seriesId = 7, scopeKey = "series", status = "cancelled"))
        val progress = mutableStateOf(emptyMap<DownloadTaskKey, Int>())
        val actions = mutableListOf<DownloadTaskKey>()
        compose.setContent {
            PixivReaderTheme(dynamicColor = false) {
                DownloadItems(
                    tab = DownloadFilter.NOVEL,
                    itemKey = DownloadEntryEntity::itemKey,
                    row = DownloadEntryEntity::downloadRow,
                    card = { entry, badge, format, open -> DownloadCard(pages, entry, badge, format, open) },
                    page = DownloadWindow(listOf(row), 60, false), progress = { it.liveProgress(progress) }, loadingMore = false,
                    onLoadMore = {}, onOpen = {}, onRetry = { actions += DownloadTaskKey(it) }, onDelete = {},
                )
            }
        }
        val retry = compose.activity.getString(R.string.downloads_retry)
        val delete = compose.activity.getString(R.string.cd_delete)
        val cancel = compose.activity.getString(com.pixiv.reader.core.ui.R.string.update_action_cancel_download)
        compose.onNodeWithText(compose.activity.getString(R.string.batch_status_cancelled)).assertIsDisplayed()
        compose.onNodeWithContentDescription(retry).performClick()
        compose.runOnIdle {
            assertEquals(listOf(DownloadTaskKey(row)), actions)
            row = row.copy(status = "downloading")
        }
        compose.onNodeWithContentDescription(cancel).assertIsDisplayed()
        compose.onAllNodesWithContentDescription(delete).assertCountEquals(0)
        compose.runOnIdle { row = row.copy(activeBatchId = 2) }
        for (description in listOf(cancel, retry, delete)) {
            compose.onAllNodesWithContentDescription(description).assertCountEquals(0)
        }
    }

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
                DownloadItems(
                    tab = DownloadFilter.NOVEL,
                    itemKey = DownloadEntryEntity::itemKey,
                    row = DownloadEntryEntity::downloadRow,
                    card = { entry, badge, format, open -> DownloadCard(pages, entry, badge, format, open) },
                    page = DownloadWindow(entries.take(limit), limit, limit < entries.size),
                    progress = { it.liveProgress(progress) },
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
