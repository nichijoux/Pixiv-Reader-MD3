package com.pixiv.reader.core.ui.component.list

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class NestedScrollIsolationTest {

    @Test
    fun `never intercepts pre-scroll or pre-fling`() = runBlocking {
        val connection = isolateVerticalNestedScroll { true }
        assertEquals(
            Offset.Zero,
            connection.onPreScroll(Offset(10f, -40f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPreFling(Velocity(80f, -600f)),
        )
    }

    @Test
    fun `absorbs leftover vertical post-scroll and post-fling when scrollable`() = runBlocking {
        val connection = isolateVerticalNestedScroll { true }
        assertEquals(
            Offset(0f, 32f),
            connection.onPostScroll(Offset.Zero, Offset(14f, 32f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Offset(0f, -18f),
            connection.onPostScroll(Offset.Zero, Offset(-6f, -18f), NestedScrollSource.SideEffect),
        )
        assertEquals(
            Velocity(0f, 520f),
            connection.onPostFling(Velocity.Zero, Velocity(90f, 520f)),
        )
    }

    @Test
    fun `passes through post-scroll and post-fling when inner list cannot scroll`() = runBlocking {
        val connection = isolateVerticalNestedScroll { false }
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(Offset.Zero, Offset(14f, 32f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Velocity.Zero,
            connection.onPostFling(Velocity.Zero, Velocity(90f, 520f)),
        )
    }
}
