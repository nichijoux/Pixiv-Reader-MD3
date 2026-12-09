package com.pixiv.reader.core.network.message

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MessageViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TestViewModel

    private class TestViewModel : MessageViewModel() {
        val state = MutableStateFlow(ToggleUiState.OFF)
        var current = true

        fun toggle(action: suspend (Boolean) -> Result<Unit>) = runToggle(
            state,
            addedRes = null,
            removedRes = null,
            isCurrent = { current },
            action = action,
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = TestViewModel()
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `rapid taps before dispatch issue only one request`() = runTest(dispatcher) {
        var requests = 0
        repeat(2) {
            viewModel.toggle { target ->
                assertEquals(true, target)
                requests++
                Result.success(Unit)
            }
        }
        assertEquals(ToggleUiState.TURNING_ON, viewModel.state.value)
        assertEquals(true, viewModel.state.value.isOn)
        runCurrent()
        assertEquals(1, requests)
        assertEquals(ToggleUiState.ON, viewModel.state.value)
    }

    @Test
    fun `optimistic toggle flips display value immediately while in flight`() {
        assertEquals(true, ToggleUiState.TURNING_ON.isOn)
        assertEquals(false, ToggleUiState.TURNING_OFF.isOn)
    }

    @Test
    fun `obsolete request cannot replace another targets state`() = runTest(dispatcher) {
        val response = CompletableDeferred<Result<Unit>>()
        viewModel.toggle { response.await() }
        runCurrent()
        viewModel.current = false
        viewModel.state.value = ToggleUiState.OFF
        response.complete(Result.success(Unit))
        runCurrent()
        assertEquals(ToggleUiState.OFF, viewModel.state.value)
    }

    @Test
    fun `thrown action failure restores the previous state`() = runTest(dispatcher) {
        viewModel.toggle { throw IllegalStateException("failed") }
        runCurrent()
        assertEquals(ToggleUiState.OFF, viewModel.state.value)
    }

    @Test
    fun `cancelled action does not leave the toggle in flight`() = runTest(dispatcher) {
        viewModel.toggle { throw CancellationException("cancelled") }
        runCurrent()
        assertEquals(ToggleUiState.OFF, viewModel.state.value)
    }
}
