package com.pixiv.reader.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ListDetailOverlayUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun resizingKeepsCommentsThenBackRestoresScrolledListWithoutReopening() {
        var wide by mutableStateOf(true)
        var routeOpened: Int? = null
        var pageBacks = 0
        compose.setContent {
            // 在任意模拟器内模拟扣除导航后的 744dp / 360dp 内容区，不依赖真机物理宽度。
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scale = minOf(1f, constraints.maxWidth / 800f, constraints.maxHeight / 360f)
                CompositionLocalProvider(LocalDensity provides Density(scale)) {
                    MaterialTheme {
                        var selected by remember { mutableStateOf<Int?>(null) }
                        BackHandler { pageBacks++ }
                        Column(Modifier.width(if (wide) 744.dp else 360.dp).height(320.dp)) {
                            Button(
                                onClick = detailPaneBackAction(selected) { pageBacks++ },
                                modifier = Modifier.testTag("up"),
                            ) { Text("Back") }
                            ListDetailOverlay(
                                selected = selected,
                                onClose = { selected = null },
                                listContent = { listMax, paneEnabled ->
                                    AdaptiveContentBox(maxWidth = listMax) {
                                        LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                                            items(100) { id ->
                                                Button(
                                                    onClick = {
                                                        if (paneEnabled) selected = id else routeOpened = id
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(56.dp).testTag("row-$id"),
                                                ) { Text("$id") }
                                            }
                                        }
                                    }
                                },
                                detailPane = {
                                    var comments by remember { mutableStateOf(false) }
                                    BackHandler(enabled = comments) { comments = false }
                                    Box(Modifier.fillMaxSize().testTag("pane")) {
                                        if (comments) {
                                            Text("Comments", Modifier.testTag("comments-$selected"))
                                        } else {
                                            Button(
                                                onClick = { comments = true },
                                                modifier = Modifier.testTag("detail-$selected"),
                                            ) { Text("Details") }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithTag("list").performScrollToIndex(36)
        compose.onNodeWithTag("row-36").performClick()
        compose.onNodeWithTag("detail-36").performClick()
        for (nextWide in listOf(false, true, false)) {
            compose.runOnIdle { wide = nextWide }
            compose.onNodeWithTag("comments-36").assertIsDisplayed()
            if (nextWide) {
                compose.onNodeWithTag("row-36").assertIsDisplayed()
            } else {
                compose.onNodeWithTag("list").assertDoesNotExist()
                // 详情空白处不应触发下层列表的手机路由。
                compose.onNodeWithTag("pane").performTouchInput { click(center) }
                compose.runOnIdle { assertNull(routeOpened) }
            }
        }
        compose.onNodeWithTag("up").performClick()
        compose.onNodeWithTag("detail-36").assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("row-36").assertIsDisplayed()
        compose.runOnIdle { wide = true }
        compose.onNodeWithTag("pane").assertDoesNotExist()
        compose.onNodeWithTag("row-36").assertIsDisplayed()
        compose.runOnIdle { wide = false }
        compose.onNodeWithTag("row-36").performClick()
        compose.runOnIdle {
            assertEquals(36, routeOpened)
            assertEquals(0, pageBacks)
        }
    }
}
