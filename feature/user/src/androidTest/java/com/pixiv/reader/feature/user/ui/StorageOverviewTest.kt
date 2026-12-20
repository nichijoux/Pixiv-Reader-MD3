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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pixiv.reader.core.common.LoadState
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
        fonts = 0, other = 1024, reclaimable = 5120,
    )

    private fun text(id: Int, vararg args: Any) =
        compose.onNodeWithText(compose.activity.getString(id, *args))

    @Test fun initialScanAndRetryOnlyShowErrorsAfterFailure() {
        var state by mutableStateOf<LoadState<StorageUsage>>(LoadState.Loading)
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageOverview(state, "0 B", { state = LoadState.Loading }, {})
                }
            }
        }
        text(R.string.storage_scan_failed).assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.storage_refresh)).assertIsNotEnabled()
        compose.runOnIdle { state = LoadState.Error() }
        text(R.string.storage_scan_failed).assertIsDisplayed()
        text(UiR.string.retry).performScrollTo().performClick()
        text(R.string.storage_scan_failed).assertDoesNotExist()
        compose.runOnIdle { state = LoadState.Content(usage) }
        text(R.string.storage_user_data, "16 KB").assertIsDisplayed()
        text(R.string.storage_scan_failed).assertDoesNotExist()
    }

    @Test fun cleanupNeedsConfirmationAndShowsOnlyReclaimableBytes() {
        val cleaned = mutableListOf<StorageUsage>()
        var data by mutableStateOf(usage)
        var refreshes = 0
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StorageOverview(LoadState.Content(data), "16.3 MB", { refreshes++ }) {
                        cleaned += it
                        data = it.copy(orphaned = 0, checkpoints = 1024, reclaimable = 0)
                    }
                }
            }
        }
        text(R.string.storage_user_data, "16 KB").assertIsDisplayed()
        text(R.string.storage_scope, "16.3 MB").assertExists()
        text(R.string.storage_reclaimable, "5 KB").assertExists()
        text(R.string.storage_clean).performScrollTo().performClick()
        text(R.string.storage_confirm, "5 KB").assertIsDisplayed()
        text(UiR.string.common_cancel).performClick()
        compose.runOnIdle { assertEquals(0, cleaned.size) }
        text(R.string.storage_clean).performScrollTo().performClick()
        text(R.string.me_clear).performClick()
        text(R.string.storage_no_unused).performScrollTo().assertIsDisplayed()
        text(R.string.storage_clean).assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.storage_refresh))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf(usage), cleaned)
            assertEquals(1, refreshes)
        }
    }

    @Test fun rescanInvalidatesConfirmationAndDisablesActions() {
        var busy by mutableStateOf(false)
        compose.setContent {
            PixivReaderTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val state = if (busy) LoadState.Loading else LoadState.Content(usage)
                    StorageOverview(state, "0 B", {}, { error("stale cleanup") })
                }
            }
        }
        text(R.string.storage_clean).performScrollTo().performClick()
        compose.runOnIdle { busy = true }
        text(R.string.me_clear).assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.storage_refresh)).assertIsNotEnabled()
        compose.runOnIdle { busy = false }
        text(R.string.storage_clean).assertExists()
        text(R.string.me_clear).assertDoesNotExist()
    }
}
