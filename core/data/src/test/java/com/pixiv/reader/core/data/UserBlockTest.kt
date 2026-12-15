package com.pixiv.reader.core.data

import com.pixiv.api.model.WebResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserBlockTest {
    @Test
    fun `无网页会话时不发送拉黑请求`() = runTest {
        val result = submitUserBlock(" ", 5L, true) { _, _ -> throw AssertionError("unexpected request") }
        assertTrue(result.exceptionOrNull() is CsrfUnavailableException)
    }

    @Test
    fun `仅业务明确成功才确认拉黑和解除拉黑`() = runTest {
        for (blocked in listOf(true, false)) {
            for (error in listOf(true, false, null)) {
                val result = submitUserBlock("test", 5L, blocked) { _, request ->
                    assertEquals("5", request.user_id)
                    assertEquals(if (blocked) "block" else "unblock", request.action)
                    WebResponse(error = error)
                }
                assertEquals(error == false, result.isSuccess)
            }
        }
    }

    @Test
    fun `取消请求不会被包装成业务失败`() = runTest {
        try {
            submitUserBlock("test", 5L, false) { _, _ -> throw CancellationException() }
            throw AssertionError("cancellation was swallowed")
        } catch (_: CancellationException) {
            // expected
        }
    }
}
