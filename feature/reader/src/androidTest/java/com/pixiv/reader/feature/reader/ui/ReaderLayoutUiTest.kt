package com.pixiv.reader.feature.reader.ui

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.state.rememberReaderTextStyle
import com.pixiv.reader.feature.reader.state.spreadIndexForChar
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderLayoutUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun themeUsesSameLayoutAndReflowDoesNotWriteProgress() {
        val blocks = mutableListOf<NovelBlock>()
        val text = buildString {
            repeat(1600) { index ->
                val line = "第$index 段，保持原文位置。".repeat(5)
                blocks.add(NovelBlock.Paragraph(line, length, length + line.length))
                appendLine(line)
            }
        }
        val doc = NovelDocument(blocks, text)
        val anchor = doc.textLength / 2
        var ink by mutableStateOf(Color.Black)
        var size by mutableStateOf(18f)
        var columns by mutableStateOf(1)
        var mode by mutableStateOf("pager")
        val drawn = AtomicReference<ChapterLayout>()
        val positions = mutableListOf<Int>()
        var page = -1
        var started = 0L
        compose.setContent {
            if (started == 0L) started = SystemClock.elapsedRealtime()
            val scrolling = mode == "scroll"
            val style = rememberReaderTextStyle(size, 0f, FontFamily.Serif, 400, 2, 0f)
            val layout = rememberChapterLayout(
                doc, anchor, style, 0.3f, if (columns == 1) 288.dp else 138.dp, 450.dp, columns, scrolling,
            ) ?: return@setContent
            val spreads = layout.spreads
            CompositionLocalProvider(LocalContentColor provides ink) {
                Box(
                    Modifier.size(320.dp, 520.dp).drawWithContent {
                        drawContent()
                        if (drawn.getAndSet(layout) !== layout) {
                            val elapsed = SystemClock.elapsedRealtime() - started
                            Log.i("ReaderLayoutTest", "mode=$mode complete=${layout.complete} drawMs=$elapsed")
                        }
                    },
                ) {
                    when (mode) {
                        "pager" -> PagerReaderContent(
                            pagerState = rememberPagerState(spreads.spreadIndexForChar(anchor)) { spreads.size },
                            spreads = spreads, pageHeight = 450.dp, restoreCharOffset = anchor,
                            onPageChange = { _, offset -> positions.add(offset) },
                            onPageInfo = { index, _ -> page = index }, jumpToChar = null,
                        )
                        "simulation" -> SimulationPageContent(
                            spreads = spreads, columns = columns, pageHeight = 450.dp,
                            backgroundColor = Color.White, restoreCharOffset = anchor, jumpToChar = null,
                            onPageChange = { _, offset -> positions.add(offset) },
                            onPageInfo = { index, _ -> page = index },
                        )
                        else -> ScrollReaderContent(
                            items = layout.items, complete = layout.complete, viewportHeight = 520,
                            restoreCharOffset = anchor, jumpToChar = null,
                            onPosition = { offset, _, _ -> positions.add(offset) }, onPageInfo = { _, _ -> },
                        )
                    }
                }
            }
        }
        fun awaitPage(previous: ChapterLayout? = null): ChapterLayout {
            compose.waitUntil(15_000) { drawn.get()?.let { it.complete && it !== previous } == true }
            compose.waitForIdle()
            val layout = drawn.get()
            if (mode != "scroll") {
                assertTrue(layout.spreads.isNotEmpty())
                assertEquals(layout.spreads.spreadIndexForChar(anchor), page)
            } else {
                assertTrue(layout.items.isNotEmpty())
            }
            return layout
        }
        val initial = awaitPage()
        compose.runOnIdle { ink = Color.White }
        compose.waitForIdle()
        assertSame(initial, drawn.get())
        compose.runOnIdle { size = 22f }
        val larger = awaitPage(initial)
        compose.runOnIdle { columns = 2 }
        val dual = awaitPage(larger)
        compose.runOnIdle { mode = "simulation" }
        compose.waitForIdle()
        assertSame(dual, drawn.get())
        assertEquals(dual.spreads.spreadIndexForChar(anchor), page)
        compose.runOnIdle { mode = "scroll" }
        awaitPage(dual)
        assertTrue("Unexpected position writes: $positions", positions.isEmpty())
    }
}
