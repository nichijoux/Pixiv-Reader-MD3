package com.pixiv.reader.feature.user.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.StorageUsage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StorageOverviewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val usage = StorageUsage(
        downloads = 1024, checkpoints = 2048, orphaned = 4096, databases = 8192,
        fonts = 0, other = 1024, reclaimable = 5120, cache = 4096,
    )

    private fun text(id: Int, vararg args: Any) =
        compose.onNodeWithText(compose.activity.getString(id, *args))

    @Test fun initialScanAndRetryOnlyShowErrorsAfterFailure() {
        var state by mutableStateOf<LoadState<StorageUsage>>(LoadState.Loading)
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageOverview(
                        state = state,
                        cacheSize = "0 B",
                        imageCacheLimit = ImageCacheLimit.MB_256,
                        onRefresh = { state = LoadState.Loading },
                        onClearCache = {},
                        onClean = {},
                        onSetImageCacheLimit = {},
                    )
                }
            }
        }
        text(R.string.storage_scan_failed).assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.storage_refresh)).assertIsNotEnabled()
        compose.runOnIdle { state = LoadState.Error() }
        text(UiR.string.retry).performScrollTo().performClick()
        text(R.string.storage_scan_failed).assertDoesNotExist()
        compose.runOnIdle { state = LoadState.Content(usage) }
        text(R.string.storage_total_usage, "20 KB").assertIsDisplayed()
        text(R.string.storage_scan_failed).assertDoesNotExist()
    }

    @Test fun cleanupNeedsConfirmationAndShowsUnifiedActions() {
        val cleaned = mutableListOf<StorageUsage>()
        var cacheCleared = 0
        var data by mutableStateOf(usage)
        var refreshes = 0
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageOverview(
                        state = LoadState.Content(data),
                        cacheSize = "4 KB",
                        imageCacheLimit = ImageCacheLimit.MB_256,
                        onRefresh = { refreshes++ },
                        onClearCache = {
                            cacheCleared++
                            data = data.copy(cache = 0L)
                        },
                        onClean = {
                            cleaned += it
                            data = it.copy(orphaned = 0, checkpoints = 1024, reclaimable = 0)
                        },
                        onSetImageCacheLimit = {},
                    )
                }
            }
        }
        text(R.string.storage_total_usage, "20 KB").assertIsDisplayed()
        text(R.string.storage_scope).assertExists()
        text(R.string.storage_reclaimable, "5 KB").assertExists()

        // 清理残留需确认，取消不执行
        text(R.string.storage_clean).performScrollTo().performClick()
        text(R.string.storage_confirm, "5 KB").assertIsDisplayed()
        text(UiR.string.common_cancel).performClick()
        compose.runOnIdle { assertEquals(0, cleaned.size) }

        text(R.string.storage_clean).performScrollTo().performClick()
        compose.onAllNodesWithText(compose.activity.getString(R.string.storage_clean_action)).onLast().performClick()
        text(R.string.storage_no_unused).performScrollTo().assertIsDisplayed()
        text(R.string.storage_clean_action).assertIsNotEnabled()

        // 清除缓存同样走统一确认闭环
        text(R.string.me_clear_cache).performScrollTo().performClick()
        text(R.string.me_cache_clear_title).assertIsDisplayed()
        compose.onAllNodesWithText(compose.activity.getString(R.string.me_clear)).onLast().performClick()

        compose.onNodeWithContentDescription(compose.activity.getString(R.string.storage_refresh))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(usage), cleaned)
            assertEquals(1, cacheCleared)
            assertEquals(1, refreshes)
        }
    }

    @Test fun silentRefreshKeepsContentAndInvalidatesConfirmation() {
        var refreshing by mutableStateOf(false)
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageOverview(
                        state = LoadState.Content(usage),
                        cacheSize = "4 KB",
                        imageCacheLimit = ImageCacheLimit.MB_256,
                        onRefresh = {},
                        onClearCache = { error("stale cache clear") },
                        onClean = { error("stale cleanup") },
                        onSetImageCacheLimit = {},
                        refreshing = refreshing,
                    )
                }
            }
        }
        text(R.string.storage_clean).performScrollTo().performClick()
        text(R.string.storage_confirm, "5 KB").assertIsDisplayed()
        compose.runOnIdle { refreshing = true }
        text(R.string.storage_confirm, "5 KB").assertDoesNotExist()
        // 静默刷新期间保留原总览数据，只禁用操作按钮
        text(R.string.storage_total_usage, "20 KB").assertIsDisplayed()
        text(R.string.storage_clean_action).assertIsNotEnabled()
        text(R.string.me_clear).assertIsNotEnabled()
        compose.runOnIdle { refreshing = false }
        text(R.string.storage_confirm, "5 KB").assertDoesNotExist()
    }
}
