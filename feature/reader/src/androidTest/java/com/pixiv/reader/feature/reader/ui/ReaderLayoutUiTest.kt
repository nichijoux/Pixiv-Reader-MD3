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
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.feature.reader.state.indexForChar
import com.pixiv.reader.feature.reader.state.rememberReaderTextStyle
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderLayoutUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun overlappingChaptersRestoreTheOriginalWindowBrightnessOnlyAfterTheLastExit() {
        var first by mutableStateOf(true)
        var second by mutableStateOf(false)
        var level by mutableStateOf(.65f)
        val window = compose.activity.window
        val original = window.attributes.screenBrightness
        try {
            compose.runOnUiThread { window.attributes = window.attributes.apply { screenBrightness = .42f } }
            compose.setContent {
                if (first) ReaderBrightnessEffect(.3f)
                if (second) ReaderBrightnessEffect(level)
            }
            compose.runOnIdle {
                assertEquals(.3f, window.attributes.screenBrightness)
                second = true
            }
            compose.runOnIdle {
                assertEquals(.65f, window.attributes.screenBrightness)
                first = false
            }
            compose.runOnIdle {
                assertEquals(.65f, window.attributes.screenBrightness)
                level = 1f
            }
            compose.runOnIdle {
                assertEquals(android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, window.attributes.screenBrightness)
                second = false
            }
            compose.runOnIdle { assertEquals(.42f, window.attributes.screenBrightness) }
        } finally {
            compose.runOnUiThread { window.attributes = window.attributes.apply { screenBrightness = original } }
        }
    }

    @Test
    fun sharedPaperRestoresTheSameAnchorAcrossModesAndReleasesTurnActions() {
        val blocks = mutableListOf<NovelBlock>()
        val text = buildString {
            repeat(120) { index ->
                val line = "第$index 段，切换阅读模式时继续从同一位置阅读。".repeat(3)
                blocks.add(NovelBlock.Paragraph(line, length, length + line.length))
                appendLine(line)
            }
        }
        val doc = NovelDocument(blocks, text)
        val paper = ReaderPaperState()
        var anchor = doc.textLength / 2
        var mode by mutableStateOf(ReaderPageMode.PAGINATE)
        var fontSize by mutableStateOf(17f)
        var columns by mutableStateOf(1)
        var visible by mutableStateOf(true)
        var jump by mutableStateOf<Int?>(null)
        val positions = mutableListOf<Int>()
        compose.setContent {
            if (visible) {
                Box(Modifier.size(340.dp, 460.dp)) {
                    ReaderChapterPaper(
                        state = paper,
                        document = doc,
                        layout = ReaderLayout(columns, 0.dp),
                        prefs = ReaderPrefsState(pageMode = mode, fontSize = fontSize),
                        themeColors = readerThemeColors(ReaderThemeMode.PAPER),
                        fontFamily = FontFamily.SansSerif,
                        restoreOffset = anchor,
                        jumpToChar = jump,
                        onJumpHandled = { jump = null },
                        onPosition = { offset, _, _ ->
                            positions.add(offset)
                            anchor = offset
                        },
                        onOpenImage = {},
                        barsVisible = false,
                        onCloseBars = {},
                        onToggleBars = {},
                        onPrevChapterRequest = { error("不应跳到上一章") },
                        onNextChapterRequest = { error("不应跳到下一章") },
                        onFailure = { throw it },
                    )
                }
            }
        }

        compose.waitUntil(15_000) { paper.pageInfo.second > 3 }
        val firstPage = compose.runOnIdle {
            assertTrue(positions.isEmpty())
            paper.pageInfo.first.also { paper.nextPage() }
        }
        compose.waitUntil(5_000) { paper.pageInfo.first == firstPage + 1 }
        val nextAnchor = compose.runOnIdle {
            assertEquals(1, positions.size)
            assertTrue(anchor > doc.textLength / 2)
            columns = 2
            mode = ReaderPageMode.SIMULATION
            anchor
        }
        compose.waitForIdle()
        compose.waitUntil(15_000) { paper.pageInfo.second > 3 }
        compose.runOnIdle {
            assertEquals(listOf(nextAnchor), positions)
            val (page, count) = paper.pageInfo
            assertTrue(paper.seekTarget((page + 0.5f) / count, doc.textLength) <= nextAnchor)
            assertTrue(paper.seekTarget((page + 1.5f) / count, doc.textLength) > nextAnchor)
            jump = 37
        }
        compose.waitUntil(5_000) { jump == null }
        compose.runOnIdle {
            assertEquals(listOf(nextAnchor, 37), positions)
            mode = ReaderPageMode.SCROLL
            columns = 1
        }
        compose.waitUntil(15_000) { paper.pageInfo == (0 to 1) }
        // 短章节重排前后都是完整布局，等行数变化后再检查，避免读到旧页码。
        fun visibleRows() = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().children.size
        val rows = visibleRows()
        compose.runOnIdle { fontSize = 31f }
        compose.waitUntil(15_000) { visibleRows() in 1 until rows }
        compose.runOnIdle {
            assertEquals(0 to 1, paper.pageInfo)
            paper.nextPage()
            assertEquals(doc.textLength / 2, paper.seekTarget(0.5f, doc.textLength))
            visible = false
        }
        compose.runOnIdle {
            paper.previousPage()
            assertEquals(0 to 0, paper.pageInfo)
            assertEquals(listOf(nextAnchor, 37), positions)
        }
    }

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
                            pagerState = rememberPagerState(spreads.indexForChar(anchor)) { spreads.size },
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
                assertEquals(layout.spreads.indexForChar(anchor), page)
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
        assertEquals(dual.spreads.indexForChar(anchor), page)
        compose.runOnIdle { mode = "scroll" }
        awaitPage(dual)
        assertTrue("Unexpected position writes: $positions", positions.isEmpty())
    }
}
