package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.core.network.translate.displayTranslationHost
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class ReaderTranslationPanelTest {
    @Test
    fun disclosureShowsOnlyTheServerHost() {
        for (host in listOf("translate.example.org", "127.0.0.1", "::1", "[::1]:8080", "my-box.local:8443")) {
            assertEquals(host, displayTranslationHost(host))
        }
    }

    @Test
    fun disclosureDoesNotRenderRawUrlsCredentialsOrQueryStrings() {
        for (unsafe in listOf(
            null, "", "user:password@service", "https://domain.example/v1", "host.example/api",
            "host.example?key=xyz", "host.example#fragment", "host.example\nOther-host", "x".repeat(261),
        )) {
            assertNull(displayTranslationHost(unsafe))
        }
    }
}
