package com.pixiv.reader.core.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

class DownloadSessionTest {
    @Test fun onlyConnectionChangesRestartAnActiveRead() = runTest {
        var version = 1
        val attempts = mutableListOf<Int>()
        val result = readOnConnection({ version }) { check ->
            attempts += version
            if (version == 1) version++
            check()
            version
        }
        assertEquals(2, result)
        assertEquals(listOf(1, 2), attempts)

        val cancelled = CancellationException("cancel")
        assertSame(cancelled, assertFailsWith<CancellationException> {
            readOnConnection({ version }) {
                version++
                throw cancelled
            }
        })
    }

    @Test fun changingOwnersStopsTheReadEvenIfTheConnectionAlsoChanges() = runTest {
        val account = MutableStateFlow(7L)
        var version = 1
        val value = whileAccountActive(account, 7) {
            readOnConnection({ version }) { check ->
                account.value = 8L
                version++
                check()
                "stale"
            }
        }
        assertNull(value)
        assertEquals(2, version)
    }
}
