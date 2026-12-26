package com.pixiv.reader.core.ui.state

import com.pixiv.reader.core.common.launchChange
import com.pixiv.reader.core.common.launchToggle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
        val saving = MutableStateFlow(false)
        var saves = 0

        fun save(action: suspend () -> Result<Unit>) = saving.launchChange(
            viewModelScope, from = false, pending = true, success = false, current = { current },
            finish = { result -> result.onSuccess { saves++ }.onFailure { notifyFailure(it) } },
        ) { action().getOrThrow() }

        fun toggle(action: suspend (Boolean) -> Result<Unit>) = state.launchToggle(
            viewModelScope, current = { current }, finish = { result -> result.onFailure { notifyFailure(it) } },
        ) { action(it).getOrThrow() }
    }

    @Test
    fun oldEditorCannotCommitOrReleaseTheNewTargetsSave() = runTest(dispatcher) {
        val pending = CompletableDeferred<Result<Unit>>()
        viewModel.save { pending.await() }
        runCurrent()
        viewModel.current = false
        viewModel.saving.value = true
        pending.complete(Result.success(Unit))
        runCurrent()
        assertEquals(0, viewModel.saves)
        assertEquals(true, viewModel.saving.value)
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

    @Test fun transientFailureSendsOneLocalizedNoticeWithoutReplaying() = runTest(dispatcher) {
        val events = mutableListOf<UiMessage>()
        var attempts = 0
        backgroundScope.launch { viewModel.message.collect { events += it } }
        viewModel.save {
            attempts++
            Result.failure(java.io.IOException("HTTP 503"))
        }
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(MessageType.ERROR, events.single().type)
        assertEquals(emptyList<Any>(), events.single().args)
        assertEquals(null, events.single().onAction)
    }

    @Test fun returnedOrWrappedCancellationDoesNotNotify() = runTest(dispatcher) {
        var count = 0
        backgroundScope.launch { viewModel.message.collect { count++ } }
        viewModel.save { Result.failure(CancellationException("cancelled")) }
        viewModel.toggle { Result.failure(java.io.IOException("stopped", CancellationException("cancelled"))) }
        runCurrent()
        assertEquals(false, viewModel.saving.value)
        assertEquals(ToggleUiState.OFF, viewModel.state.value)
        assertEquals(0, count)
    }

    @Test
    fun `cancelled action does not leave the toggle in flight`() = runTest(dispatcher) {
        viewModel.toggle { throw CancellationException("cancelled") }
        runCurrent()
        assertEquals(ToggleUiState.OFF, viewModel.state.value)
    }
}
