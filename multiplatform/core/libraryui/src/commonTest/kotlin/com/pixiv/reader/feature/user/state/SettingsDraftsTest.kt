package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.network.session.InvalidNetworkForm
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.feature.user.ui.networkFailure
import com.pixiv.reader.shared.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsDraftsTest {
    private val network = NetworkForm("mirror.invalid")
    private val saved = TranslationSettings(llmPresets = listOf(LlmPreset("Demo", "https://example.invalid")))

    @Test fun onlyInvalidInputPromptsForHostAndPort() {
        assertEquals(Res.string.network_invalid, InvalidNetworkForm().networkFailure(Res.string.network_err_generic).messageRes)
        assertEquals(Res.string.network_err_generic,
            IllegalArgumentException().networkFailure(Res.string.network_err_generic).messageRes)
        assertEquals(Res.string.network_save_failed,
            IllegalStateException().networkFailure(Res.string.network_save_failed).messageRes)
    }

    @Test fun savedProxySurvivesDraftCleanupAndANewerEditWins() {
        val state = SettingsDrafts()
        val proxy = NetworkForm(proxyMode = "http", proxyHost = "localhost", proxyPort = "8080")
        state.editNetwork(proxy, NetworkForm())
        state.networkSaved(proxy)
        assertNull(state.network)
        assertFalse(state.hasChanges(proxy, saved))
        state.editNetwork(network, proxy)
        state.networkSaved(proxy)
        assertEquals(network, state.network)
        assertTrue(state.hasChanges(proxy, saved))
        state.editNetwork(NetworkForm(), saved = null)
        state.networkSaved(proxy)
        assertEquals(NetworkForm(), state.network)
        assertTrue(state.hasChanges(proxy, saved))
    }

    @Test fun disabledProxyAndSavedPresetsDoNotPromptButInputIsPreserved() {
        val state = SettingsDrafts()
        val typed = network.copy(imageHost = " MIRROR.INVALID  ", proxyHost = "host")
        state.editNetwork(typed, network)
        state.editTranslation(saved.form(), saved)
        assertFalse(state.hasChanges(network, saved))
        assertEquals(typed, state.network)
        assertNull(state.translation)
        state.editNetwork(typed.copy(proxyMode = "http"), network)
        assertTrue(state.hasChanges(network, saved))
        state.clear()
        assertNull(state.network)
        assertFalse(state.hasChanges(network, saved))
    }

    @Test fun aLateSaveOnlyClearsTheSubmittedFormAndDiscardDoesNotTouchStorage() {
        val state = SettingsDrafts()
        val mirror = network.copy(imageHost = "next.invalid")
        val changed = saved.form().copy(llmModel = "fixture")
        state.editNetwork(mirror, network)
        state.editTranslation(changed, saved)
        state.networkSaved(mirror)
        assertNull(state.network)
        assertTrue(state.hasChanges(mirror, saved))
        state.editTranslation(changed.copy(llmModel = "new"), saved)
        state.translationSaved(changed)
        assertEquals("new", state.translation?.llmModel)
        state.clear()
        assertNull(state.translation)
        assertEquals(1, saved.llmPresets.size)
        assertFalse(state.hasChanges(network, saved))
    }
}
