package com.pixiv.reader.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppReleaseAsset
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.input.UpdateReleaseDialog
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UpdateReleaseDialogUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun downloadWorksBeforeHistoryArrivesAndChangingTargetClearsOldNotes() {
        val result = CompletableDeferred<List<ReleaseNote>>()
        var downloads = 0
        var target by mutableStateOf("v0.8.3")
        compose.setContent {
            MaterialTheme {
                UpdateReleaseDialog(
                    release = AppRelease(
                        tagName = target,
                        name = target,
                        body = "Only $target",
                        htmlUrl = "",
                        assets = listOf(AppReleaseAsset("universal.apk", "https://example.org/app.apk", 42L)),
                    ),
                    currentVersion = "0.7.1",
                    fetchHistory = { release, from ->
                        assertEquals("0.7.1", from)
                        if (release.tagName == "v0.8.3") result.await() else null
                    },
                    title = "Update",
                    dismissText = "Later",
                    downloadState = UpdateDownloadState.Idle,
                    onStartDownload = { downloads++ },
                    onCancelDownload = {},
                    onOpenBrowser = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("Only v0.8.3").assertIsDisplayed()
        val action = compose.activity.getString(CoreUiR.string.update_action_download_now)
        compose.onNodeWithText(action).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, downloads)
            result.complete(
                listOf(
                    ReleaseNote("v0.8.3", "- **Latest**：Latest fix"),
                    ReleaseNote("v0.8.2", "- **Earlier**：Earlier details"),
                ),
            )
        }
        compose.onNodeWithText("Only v0.8.3").assertDoesNotExist()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("v0.8.2"))
        compose.onNodeWithText("v0.8.2").performClick()
        list.performScrollToNode(hasText("Earlier details", substring = true))
        compose.onNodeWithText("Earlier details", substring = true).assertIsDisplayed()
        compose.onNodeWithText(action).assertIsDisplayed()
        compose.runOnIdle { target = "v0.8.4" }
        compose.onNodeWithText("Only v0.8.4").assertIsDisplayed()
        compose.onNodeWithText("v0.8.2").assertDoesNotExist()
    }

    @Test fun stableAfterPreviewKeepsOriginalBodyAndExplainsOverlap() {
        compose.setContent {
            MaterialTheme {
                UpdateReleaseDialog(
                    release = AppRelease("v0.8.5", "", "Original release body", ""),
                    currentVersion = "0.8.5-beta.3",
                    fetchHistory = { release, _ -> listOf(ReleaseNote(release.tagName, "Archive")) },
                    title = "Update",
                    dismissText = "Later",
                    downloadState = UpdateDownloadState.Idle,
                    onStartDownload = {},
                    onCancelDownload = {},
                    onOpenBrowser = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText(compose.activity.getString(CoreUiR.string.update_history_rollup)).assertExists()
        compose.onNodeWithText("Original release body").assertExists()
        compose.onNodeWithText("Archive").assertDoesNotExist()
    }
}
