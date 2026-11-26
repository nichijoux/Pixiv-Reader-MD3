package com.pixiv.reader.feature.novel.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class NovelDownloadSheetScrollTest {

    @Test
    fun `partial list max height caps at 280dp on tall screens and scales on short screens`() {
        assertEquals(280.dp, partialChapterListMaxHeight(screenHeightDp = 900))
        assertEquals(280.dp, partialChapterListMaxHeight(screenHeightDp = 800))
        assertEquals(224.dp, partialChapterListMaxHeight(screenHeightDp = 640))
        assertEquals(126.dp, partialChapterListMaxHeight(screenHeightDp = 360))
        assertEquals(0.dp, partialChapterListMaxHeight(screenHeightDp = -100))
    }

    @Test
    fun `partial list scroll connection does not steal pre-scroll or pre-fling`() = runBlocking {
        val connection = createPartialListScrollConnection()
        assertEquals(
            Offset.Zero,
            connection.onPreScroll(Offset(12f, -48f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPreFling(Velocity(100f, -800f)),
        )
    }

    @Test
    fun `partial list scroll connection consumes leftover vertical post-scroll and post-fling only`() =
        runBlocking {
            val connection = createPartialListScrollConnection()
            assertEquals(
                Offset(0f, 36f),
                connection.onPostScroll(
                    consumed = Offset.Zero,
                    available = Offset(15f, 36f),
                    source = NestedScrollSource.UserInput,
                ),
            )
            assertEquals(
                Offset(0f, -24f),
                connection.onPostScroll(
                    consumed = Offset.Zero,
                    available = Offset(-8f, -24f),
                    source = NestedScrollSource.SideEffect,
                ),
            )
            assertEquals(
                Velocity(0f, 640f),
                connection.onPostFling(
                    consumed = Velocity.Zero,
                    available = Velocity(120f, 640f),
                ),
            )
        }
}
