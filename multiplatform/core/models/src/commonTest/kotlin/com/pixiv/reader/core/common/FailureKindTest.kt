package com.pixiv.reader.core.common

import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FailureKindTest {
    @Test fun retryHintsDistinguishAuthorizationFromTemporaryFailures() {
        for ((text, expected) in mapOf(
            "unable to resolve host" to FailureKind.CONNECTION,
            "TIMED OUT" to FailureKind.TIMEOUT,
            "HTTP 408" to FailureKind.TIMEOUT,
            "HTTP/2 429" to FailureKind.RATE_LIMIT,
            "HTTP 503 unavailable" to FailureKind.SERVER,
        )) {
            assertEquals(expected, IllegalStateException("wrapper", IllegalStateException(text)).feedbackFailure())
            assertTrue(expected.retryable)
        }
        assertEquals(FailureKind.AUTH, failureKind("invalid_grant"))
        assertEquals(FailureKind.FORBIDDEN, failureKind("HTTP 403"))
        assertEquals(FailureKind.NOT_FOUND, failureKind("HTTP 404"))
        assertFalse(failureKind("HTTP 401").retryable)
        assertEquals(FailureKind.OTHER, failureKind("HTTP 4011"))
        assertEquals(FailureKind.OFFLINE, failureKind("HTTP 401", online = false))
        assertNull(IllegalStateException("timeout", CancellationException("stopped")).feedbackFailure())
    }
}
